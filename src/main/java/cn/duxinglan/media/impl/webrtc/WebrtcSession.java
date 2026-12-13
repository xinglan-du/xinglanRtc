 /*
  * 版权所有 (c) 2025 www.duxinglan.cn
  *
  * 项目名称：xinglanRtc
  *
  * 本文件属于 xinglanRtc 项目的一部分。
  *
  * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
  * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
  * 收费运维、收费技术支持等行为。
  *
  * 详情请参阅项目根目录下的 LICENSE 文件。
  */
 package cn.duxinglan.media.impl.webrtc;


 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.core.consumer.Consumer;
 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.core.producer.Producer;
 import cn.duxinglan.media.core.stream.MediaSink;
 import cn.duxinglan.media.core.stream.MediaSinkFactory;
 import cn.duxinglan.media.core.stream.MediaStream;
 import cn.duxinglan.media.core.stream.Router;
 import cn.duxinglan.media.core.transport.MediaPacketSender;
 import cn.duxinglan.media.impl.context.InboundMediaContext;
 import cn.duxinglan.media.impl.context.MediaContext;
 import cn.duxinglan.media.impl.context.OutboundMediaContext;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.PsFbRtcpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpGroupPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.SenderReportRtcpPacket;
 import cn.duxinglan.media.impl.webrtc.consumer.WebrtcConsumer;
 import cn.duxinglan.media.impl.webrtc.producer.WebrtcProducer;
 import cn.duxinglan.media.transport.udp.BasePacket;
 import cn.duxinglan.media.util.UUIDUtils;
 import cn.duxinglan.sdp.entity.ssrc.SSRC;
 import cn.duxinglan.sdp.entity.ssrc.SsrcGroup;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import io.netty.util.concurrent.EventExecutor;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.Nullable;

 import java.util.*;
 import java.util.concurrent.ConcurrentHashMap;
 import java.util.concurrent.RejectedExecutionException;
 import java.util.concurrent.CompletableFuture;
 import java.util.concurrent.CompletionStage;
 import java.util.concurrent.ScheduledFuture;
 import java.util.concurrent.TimeUnit;
 import java.util.concurrent.atomic.AtomicInteger;

 /**
  * 表示一个 WebRTC 会话的实现类。
  * 该类负责处理媒体会话中的生产者和消费者之间的交互，
  * 并提供会话中相关媒体流和信令的管理。
  * 一个session代表的是一个客户端，一个客户端可以有多个生产者和消费者。
  * 媒体状态及协商变更归属固定执行器，跨会话通过有界消息提交，关闭后排队媒体仅执行资源清理。
  * <p>
  * 主要实现以下功能：
  * - 管理和存储生产者与消费者。
  * - 处理 RTP 和 RTCP 数据包，维护会话内的媒体数据流。
  * - 提供媒体会话的会话标识符。
  * - 创建媒体的接收端（Consumer）单元。
  * - 管理路由器（Router）和通道上下文（ChannelContext）。
  */
 @Slf4j
 public class WebrtcSession implements MediaSession, MediaSinkFactory, Consumer.ConsumerEvent, Producer.ProducerEvent {

     /**
      * 会话的唯一标识符，用于区分不同的 WebRTC 会话。
      */
     private final String sessionId = UUIDUtils.createUUID();

     /**
      * 表示当前 WebRTC 会话中的生产者映射关系。
      * 该映射的键为生产者的唯一标识符 SSRC（以 Long 类型表示），值为具体的生产者对象。
      * <p>
      * 使用线程安全的 {@code ConcurrentHashMap} 来存储生产者信息以支持并发访问。
      * 生产者是 WebRTC 会话中用来提供媒体流的实体，可以通过 SSRC 识别并参与传输协议的处理。
      * <p>
      * 在以下场景中起到重要作用：
      * 1. 确保会话中的生产者可以通过其 SSRC 快速检索。
      * 2. 提供对生产者的线程安全操作，例如添加、删除或查找。
      * 3. 为媒体处理逻辑（例如 RTP 和 RTCP 数据包处理）提供关联的生产者上下文。
      */
     private final Map<Long, Producer> producers = new ConcurrentHashMap<>();

     /**
      * 按会话内 MID 登记发布版本，生命周期仅由所属媒体执行器管理。
      */
     private final Map<String, PublishedTrack> publishedTracks = new LinkedHashMap<>();

     /**
      * 保存发布时的参数副本，重新协商时不与可变媒体上下文一起变化。
      *
      * @param producer 当前发布版本
      * @param info     当前发布版本的独立协商参数
      */
     private record PublishedTrack(WebrtcProducer producer, MediaLineInfo.Info info) {
     }

     /**
      * 表示一个线程安全的消费者集合，用于管理会话中的所有 {@code Consumer} 实例。
      * <ul>
      * - 键为 {@code Long} 类型，通常用于表示消费者的唯一标识符（例如 SSRC）。
      * - 值为 {@code Consumer} 接口实例，表示与媒体数据接收和处理相关的对象。
      * </ul>
      * <p>
      * 主要用途包括：
      * 1. 存储和管理会话中的所有消费者。
      * 2. 支持根据 SSRC 快速检索对应的消费者对象，便于对消费者的操作，如发送媒体数据或其他指令。
      * 3. 提供线程安全性，确保在多线程环境下对消费者集合的访问和更新不会产生竞态条件。
      * <p>
      * 该集合在实时通信场景中非常重要，因为它为 RTP/RTCP 数据包的路由和处理提供了基础设施支持。
      */
     private final Map<Long, Consumer> consumers = new ConcurrentHashMap<>();

     /**
      * 表示会话中管理媒体流路由的核心组件。
      * <p>
      * 变量 {@code router} 用于处理媒体流的发布与订阅操作。它是 {@link Router}
      * 接口的实例，负责实现以下功能：
      * <p>
      * 1. 媒体流的管理：支持将媒体流发布到路由器以及取消发布。
      * 2. 订阅机制：允许会话内部或外部组件订阅已发布的媒体流，并根据需求分发数据。
      * <p>
      * 该组件在 WebRTC 会话中起到关键作用，确保生产者与消费者之间的媒体数据流转。
      */
     private Router router;

     /**
      * 表示会话事件的接口，用于在处理会话中SDP 媒体行添加或修改时的事件回调。
      * <p>
      * 该字段是不可变的，用于管理和触发会话中的相关事件操作。
      * 它是 WebrtcSession 类的关键依赖，在某些操作（如添加或转换SDP 媒体行信息）中
      * 扮演委托者的角色。
      */
     private final SessionEvent sessionEvent;

     /**
      * 表示 WebRTC 会话上下文中的通道上下文对象，用于管理与远程端的通信细节。
      * <p>
      * 该变量主要用于维护通道的状态和功能，如获取远端地址、发送数据包或分配缓冲区等操作。
      * 在 WebRTC 会话中，这一上下文有助于支持 RTP 和 RTCP 数据的处理以及相关的媒体流管理。
      */
     private ChannelContext channelContext;

     /**
      * 当前会话固定使用的媒体执行器。
      * 由服务统一分配和关闭，Session 不拥有该执行器的生命周期。
      */
     private final EventExecutor mediaExecutor;

     /**
      * 当前会话的媒体发送器，未绑定时为空；仅由所属媒体执行器读写。
      */
     private @Nullable MediaPacketSender mediaPacketSender;


     /**
      * 保护任务接纳与关闭任务的提交顺序，不在锁内执行媒体业务。
      */
     private final Object submissionLock = new Object();
     /**
      * 会话是否已停止接纳新任务，供跨线程入口快速检查。
      */
     private volatile boolean closed;
     /**
      * 待处理媒体任务数量（包含执行中的任务），限制为 1024。
      */
     private final AtomicInteger pendingPackets = new AtomicInteger();
     /**
      * 待处理控制任务数量，独立预留 256 个位置。
      */
     private final AtomicInteger pendingControls = new AtomicInteger();
     /**
      * RR 定时任务，仅由会话执行器创建和取消。
      */
     private ScheduledFuture<?> receiverReportFuture;
     /**
      * SR 定时任务，仅由会话执行器创建和取消。
      */
     private ScheduledFuture<?> senderReportFuture;
     /**
      * 关闭清理完成通知，调用方不得在媒体执行器中等待。
      */
     private final CompletableFuture<Void> closeFuture = new CompletableFuture<>();

     /**
      * 在已绑定传输后启动报告任务，避免构造阶段发布未初始化的会话。
      */
     private void startReports() {
         if (closed || receiverReportFuture != null) return;
         receiverReportFuture = mediaExecutor.scheduleAtFixedRate(
                 () -> runReport("RR", this::sendReceiverReport), 2, 1, TimeUnit.SECONDS);
         senderReportFuture = mediaExecutor.scheduleAtFixedRate(
                 () -> runReport("SR", this::sendSenderReport), 3, 1, TimeUnit.SECONDS);
     }

     /**
      * 隔离周期任务异常，避免某次报告失败永久停止调度。
      *
      * @param type 报告类型
      * @param task 报告生成逻辑
      */
     private void runReport(String type, Runnable task) {
         if (closed) return;
         try {
             task.run();
         } catch (Exception e) {
             log.warn("生成RTCP报告失败，sessionId:{}, type:{}", sessionId, type, e);
         }
     }

     /**
      * 在所属会话执行器内读取上行统计并生成 RR。
      */
     private void sendReceiverReport() {
         List<RtcpPacket> rtcpPackets = new ArrayList<>();
         //对于服务器生产者是接收上行媒体数据的一方，需要向发布端发送 RR
         Collection<Producer> uniqueProducers = new HashSet<>(producers.values());

         for (Producer value : uniqueProducers) {
             RtcpPacket rtcpPacket = value.generatedRtcp();
             if (rtcpPacket != null) {
                 rtcpPackets.add(rtcpPacket);
             }
         }

         if (!rtcpPackets.isEmpty()) {
             sendMediaPacket(new RtcpGroupPacket(rtcpPackets.toArray(new RtcpPacket[]{})));
         }
     }

     /**
      * 在所属会话执行器内读取下行统计并生成 SR。
      */
     private void sendSenderReport() {
         Collection<Consumer> uniqueConsumers = new HashSet<>(consumers.values());
         List<RtcpPacket> rtcpPackets = new ArrayList<>();
         for (Consumer uniqueConsumer : uniqueConsumers) {
             RtcpPacket[] rtcpPacket = uniqueConsumer.generatedRtcp();
             if (rtcpPacket != null) {
                 rtcpPackets.addAll(Arrays.asList(rtcpPacket));
             }
         }


         if (!rtcpPackets.isEmpty()) {
             sendMediaPacket(new RtcpGroupPacket(rtcpPackets.toArray(new RtcpPacket[]{})));
         }
     }


     /**
      * 创建固定执行器上的会话，定时任务在绑定发送器后启动。
      *
      * @param sessionEvent  媒体协商上下文提供方
      * @param mediaExecutor 生命周期内固定的媒体执行器
      */
     public WebrtcSession(SessionEvent sessionEvent, EventExecutor mediaExecutor) {
         this.sessionEvent = sessionEvent;
         this.mediaExecutor = mediaExecutor;


     }


     @Override
     public String getSessionId() {
         return sessionId;
     }

     /**
      * 在所属执行器同步处理已解密的 RTP，借用输入引用。
      *
      * @param rtpPacket 当前任务持有的 RTP 包
      */
     @Override
     public void onRtpPacket(ChannelInRtpPacket rtpPacket) {
         if (closed) return;
         if (!inMediaThread()) {
             log.error("拒绝跨线程RTP状态访问，sessionId:{}", sessionId);
             return;
         }
         log.debug("接收到rtp包，当前对象地址:{}", this);
         long ssrc = rtpPacket.getRtpPacket().getSsrc();
         producers.computeIfPresent(ssrc, (_, producer) -> {
             producer.onRtpPacket(rtpPacket);
             return producer;
         });
     }


     /**
      * 在所属执行器同步路由已解析 RTCP，处理后不保留报文视图。
      *
      * @param rtcpPackets 已解析的组包
      */
     @Override
     public void onRtcpPacket(List<RtcpPacket> rtcpPackets) {
         if (closed) return;
         if (!inMediaThread()) {
             log.error("拒绝跨线程RTCP状态访问，sessionId:{}", sessionId);
             return;
         }
         log.debug("接收到rtcp包，当前对象地址:{}", this);
         for (RtcpPacket rtcpPacket : rtcpPackets) {
             long ssrc = 0;
             switch (rtcpPacket) {
                 case SenderReportRtcpPacket senderReportRtcpPacket -> ssrc = senderReportRtcpPacket.getSsrc();
                 case PsFbRtcpPacket psFbRtcpPacket -> ssrc = psFbRtcpPacket.getMediaSsrc();
                 default -> log.debug("未实现的rtcp处理:{}", rtcpPacket);
             }
             if (producers.containsKey(ssrc)) {
                 producers.get(ssrc).onRtcpPacket(rtcpPacket);
             } else if (consumers.containsKey(ssrc)) {
                 consumers.get(ssrc).onRtcpPacket(rtcpPacket);
             }
         }
     }

     /**
      * 停止接纳任务，并在已接纳任务之后取消定时任务及释放媒体关系。
      */
     @Override
     public void release() {
         synchronized (submissionLock) {
             if (closed) return;
             closed = true;
             try {
                 // 关闭任务不受业务队列额度限制，防止过载时无法清理
                 mediaExecutor.execute(() -> {
                     try {
                         if (receiverReportFuture != null) receiverReportFuture.cancel(false);
                         if (senderReportFuture != null) senderReportFuture.cancel(false);
                         if (router != null) router.removeSession(sessionId);
                         for (Consumer consumer : new HashSet<>(consumers.values())) consumer.close();
                         for (Producer producer : new HashSet<>(producers.values())) {
                             if (producer instanceof WebrtcProducer webrtcProducer) webrtcProducer.close();
                         }
                         consumers.clear();
                         producers.clear();
                         publishedTracks.clear();
                         mediaPacketSender = null;
                         channelContext = null;
                         closeFuture.complete(null);
                     } catch (Exception e) {
                         log.error("会话关闭失败，sessionId:{}", sessionId, e);
                         closeFuture.completeExceptionally(e);
                     }
                 });
             } catch (RejectedExecutionException e) {
                 log.error("执行器提前关闭，无法清理会话，sessionId:{}", sessionId, e);
                 closeFuture.completeExceptionally(e);
             }
         }
     }

     /**
      * @return 会话关闭清理完成的异步结果
      */
     public CompletionStage<Void> closeCompletion() {
         return closeFuture;
     }


     /**
      * 将媒体路由绑定到所属会话执行器。
      *
      * @param router 管理媒体发布、订阅和转发关系的路由器
      */
     @Override
     public void addRouter(Router router) {
         executeMediaTask("绑定路由", () -> {
             if (closed) return;
             this.router = router;
             router.subscribe(sessionId, this);
             for (Producer producer : new HashSet<>(producers.values())) router.publish(sessionId, producer);
         });
     }

     /**
      * 将发送器绑定排入当前会话执行器，执行后替换此前的发送器引用。
      * 本方法不关闭原发送器；首次绑定后启动所属执行器上的 SR/RR 定时任务。
      *
      * @param sender 已完成初始化的媒体发送器
      * @return 是否成功提交绑定任务；参数为空或执行器拒绝时返回 false
      */
     @Override
     public boolean bindMediaPacketSender(MediaPacketSender sender) {
         if (sender == null) {
             log.warn("媒体发送器为空，拒绝绑定，sessionId:{}", sessionId);
             return false;
         }
         // 发送器引用的变更与后续媒体任务在同一执行器中串行执行
         return executeMediaTask("绑定媒体发送器", () -> {
             if (closed) return;
             this.mediaPacketSender = sender;
             startReports();
         });
     }

     /**
      * 串行更新当前媒体通道。
      *
      * @param channelContext 新通道
      */
     @Override
     public void addChannelContext(ChannelContext channelContext) {
         executeMediaTask("绑定通道", () -> this.channelContext = channelContext);
     }

     /**
      * 串行移除当前通道，旧通道的迟到事件不影响新通道。
      *
      * @param channelContext 待移除通道
      */
     @Override
     public void removeChannelContext(ChannelContext channelContext) {
         executeMediaTask("移除通道", () -> {
             if (this.channelContext == channelContext) {
                 this.channelContext = null;
                 this.mediaPacketSender = null;
             }
         });
     }


     /**
      * 按 MID 更新订阅映射和发布格式，仅在停止或流身份变化时撤销发布。
      *
      * @param mediaContext 已确认的完整媒体上下文
      */
     public void onMediaLinesParsed(MediaContext mediaContext) {
         if (closed) {
             return;
         }
         if (!inMediaThread()) {
             log.warn("媒体协商更新不在所属执行器，sessionId:{}", sessionId);
             return;
         }
         // 同一 Consumer 可同时登记主 SSRC 和 RTX SSRC，只在应答提交后刷新一次。
         for (Consumer consumer : new HashSet<>(consumers.values())) {
             if (consumer instanceof WebrtcConsumer webrtcConsumer) {
                 webrtcConsumer.refreshPayloadMapping();
             }
         }
         InboundMediaContext inboundMediaContext = mediaContext.getInboundMediaContext();
         Map<String, InboundMediaContext.InboundMediaLineContext> activeLines = new LinkedHashMap<>();
         for (InboundMediaContext.InboundMediaLineContext line : inboundMediaContext.getInboundMediaLines()) {
             activeLines.put(line.getMid(), line);
         }
         // 流身份稳定时保留路由和统计，源执行器先通知格式更新，再处理后续 RTP。
         for (String mid : new ArrayList<>(publishedTracks.keySet())) {
             PublishedTrack published = publishedTracks.get(mid);
             InboundMediaContext.InboundMediaLineContext current = activeLines.get(mid);
             if (current != null && published.info().hasSameStreamIdentity(current.getInfo())) {
                 if (!published.info().hasSamePayloads(current.getInfo())) {
                     MediaLineInfo.Info snapshot = current.getInfo().snapshot();
                     published.producer().refreshSourcePayloads();
                     publishedTracks.put(mid, new PublishedTrack(published.producer(), snapshot));
                 }
                 continue;
             }
             if (current != null) {
                 log.info("发布媒体参数变化，sessionId:{}, mid:{}, oldSsrcs:{}, newSsrcs:{}, oldPts:{}, newPts:{}",
                         sessionId, mid, published.info().getSsrcMap().keySet(), current.getInfo().getSsrcMap().keySet(),
                         published.info().getNegotiatedPayloads().keySet(), current.getInfo().getNegotiatedPayloads().keySet());
             }
             publishedTracks.remove(mid);
             producers.values().removeIf(producer -> producer == published.producer());
             if (router != null) {
                 router.unpublish(sessionId, published.producer());
             }
             published.producer().close();
             log.info("撤销媒体发布，sessionId:{}, mid:{}", sessionId, mid);
         }
         for (InboundMediaContext.InboundMediaLineContext line : activeLines.values()) {
             if (publishedTracks.containsKey(line.getMid())) {
                 continue;
             }
             MediaLineInfo.Info snapshot = line.getInfo().snapshot();
             WebrtcProducer producer = new WebrtcProducer(inboundMediaContext, line, this, this);
             publishedTracks.put(line.getMid(), new PublishedTrack(producer, snapshot));
             // 主媒体流和 RTX 都按协商 SSRC 进入同一条 MID 轨道。
             for (long ssrc : line.getAllSsrc()) {
                 producers.put(ssrc, producer);
             }
             if (router != null) {
                 router.publish(sessionId, producer);
             }
         }
     }

     /**
      * 根据输入的媒体流创建一个 MediaSink 对象。
      * 如果输入的媒体流为 {@link WebrtcProducer} 类型，
      * 则会基于媒体流的接收信息生成对应的 {@link WebrtcConsumer}，
      * 并将其与相应的 SSRC 映射到一起。
      *
      * @param mediaStream 输入的 {@link MediaStream} 对象，用于提供媒体流的数据源。
      *                    如果媒体流是 WebRTC 生产者 ({@link WebrtcProducer})，将基于其信息创建消费者。
      * @return 返回创建的 {@link MediaSink} 对象。
      * 如果输入的媒体流不是 {@link WebrtcProducer} 类型，则返回 null。
      */
     @Override
     public @Nullable MediaSink createMediaSink(MediaStream mediaStream) {
         // 同步接口只支持同执行器调用；路由必须使用异步接口获取源信息
         if (!inMediaThread() || closed) {
             log.warn("拒绝跨线程同步创建消费者，sessionId:{}", sessionId);
             return null;
         }
         if (mediaStream instanceof WebrtcProducer webrtcProducer) {
             if (webrtcProducer.inOwnerThread()) {
                 return createConsumer(webrtcProducer.getMediaInfoType(), webrtcProducer.copyInfo(),
                         webrtcProducer.getSourceSessionId(), webrtcProducer.getMid());
             }
         }
         return null;
     }

     /**
      * 先在源会话复制协商数据，再在目标会话创建消费者，不阻塞任一执行器。
      *
      * @param mediaStream 已发布媒体流
      * @return 消费者异步创建结果
      */
     @Override
     public CompletionStage<MediaSink> createMediaSinkAsync(MediaStream mediaStream) {
         if (!(mediaStream instanceof WebrtcProducer)) {
             return CompletableFuture.completedFuture(null);
         }
         WebrtcProducer producer = (WebrtcProducer) mediaStream;
         CompletableFuture<MediaSink> result = new CompletableFuture<>();
         producer.describeAsync().whenComplete((description, failure) -> {
             if (failure != null) {
                 result.completeExceptionally(failure);
                 return;
             }
             boolean submitted = executeMediaTask("创建消费者", () -> {
                 try {
                     result.complete(closed ? null : createConsumer(description.type(), description.info(),
                             description.sourceSessionId(), description.mid()));
                 } catch (Exception e) {
                     log.warn("创建消费者失败，sessionId:{}", sessionId, e);
                     result.completeExceptionally(e);
                 }
             });
             if (!submitted) result.complete(null);
         });
         return result;
     }

     /**
      * 在目标会话中创建消费者并更新下行协商数据。
      *
      * @param mediaInfoType   媒体类型
      * @param readInfo        源会话提供的独立数据副本
      * @param sourceSessionId 源会话标识
      * @param sourceMid       源轨道 MID
      * @return 新的消费者
      */
     private MediaSink createConsumer(MediaInfoType mediaInfoType, MediaLineInfo.Info readInfo,
                                      String sourceSessionId, String sourceMid) {
         OutboundMediaContext outboundMediaContext = sessionEvent.getOutboundMediaContext();
         MediaLineInfo.Info sendInfo = transformedInfo(readInfo);
         if (sendInfo == null) {
             log.warn("源媒体流缺少 SSRC，无法创建消费者，sessionId:{}", sessionId);
             return null;
         }
         // 协商修改和消费者登记均在目标会话内完成
         String mid = outboundMediaContext.addSendMediaLineInfo(mediaInfoType, sendInfo, sourceSessionId, sourceMid);
         WebrtcConsumer consumer = new WebrtcConsumer(outboundMediaContext, mid, this, this, readInfo.getNegotiatedPayloads());
         for (long ssrc : consumer.getSsrcs()) consumers.put(ssrc, consumer);
         return consumer;
     }


     /**
      * 将输入的SDP 媒体行参数对象转换为新的SDP 媒体行参数对象，修改其 SSRC 和 SSRC 组信息。
      *
      * @param readInfo 输入的 {@link MediaLineInfo.Info} 对象，表示包含接收端媒体信息的数据结构，
      *                 包括 SSRC 映射、SSRC 组以及 RTP 负载类型等。
      * @return 返回一个新的 {@link MediaLineInfo.Info} 对象，包含经过转换的 SSRC 映射和 SSRC 组信息。
      * 如果输入的 SSRC 映射为空或不存在，返回 null。
      */
     private MediaLineInfo.Info transformedInfo(MediaLineInfo.Info readInfo) {
         List<SsrcGroup> readSsrcGroups = readInfo.getSsrcGroups();
         Map<Long, SSRC> readSsrcMap = readInfo.getSsrcMap();
         if (readSsrcMap == null || readSsrcMap.isEmpty()) {
             return null;
         }

         Map<Long, SSRC> sendInfoSsrc = new LinkedHashMap<>();
         List<SsrcGroup> sendSsrcGroups = new ArrayList<>();


         Map<Long, Long> temporarySsrcMap = new HashMap<>(readSsrcMap.size());
         for (Map.Entry<Long, SSRC> longSSRCEntry : readSsrcMap.entrySet()) {
             long generateSsrc = SsrcGenerator.generateSsrc();
             SSRC readSSrc = longSSRCEntry.getValue();
             SSRC ssrc = new SSRC();
             ssrc.setSsrc(generateSsrc);
             ssrc.setCname(readSSrc.getCname());
             ssrc.setStreamId(readSSrc.getStreamId());
             temporarySsrcMap.put(longSSRCEntry.getKey(), generateSsrc);
             sendInfoSsrc.put(ssrc.getSsrc(), ssrc);
         }


         for (SsrcGroup readSsrcGroup : readSsrcGroups) {
             SsrcGroup ssrcGroup = new SsrcGroup();
             ssrcGroup.setSsrcGroupType(readSsrcGroup.getSsrcGroupType());
             for (Long readSsrc : readSsrcGroup.getSsrcList()) {
                 Long sendSsrc = temporarySsrcMap.get(readSsrc);
                 if (sendSsrc != null) {
                     ssrcGroup.addSsrc(sendSsrc);
                 }

             }
             sendSsrcGroups.add(ssrcGroup);
         }


         MediaLineInfo.Info info = new MediaLineInfo.Info();
         info.setSsrcMap(sendInfoSsrc);
         info.setSsrcGroups(sendSsrcGroups);
         info.setRtpPayloads(readInfo.getRtpPayloads());
         return info;

     }

     /**
      * 同步编码并发送 Consumer 的 RTP 包，不持有输入 payload。
      *
      * @param packet 所属会话中已完成改写的 RTP 包
      */
     @Override
     public void onConsumerRtpPacket(BasePacket packet) {
         sendMediaPacket(packet);
     }

     /**
      * 在所属会话中发送本地生成的 RTCP。
      *
      * @param packet 本地 RTCP 组包
      */
     @Override
     public void onRtcpPacket(BasePacket packet) {
         sendMediaPacket(packet);
     }

     /**
      * 媒体发送统一出口，禁止错误线程访问密码学状态。
      *
      * @param packet 尚未编码的媒体包
      */
     private void sendMediaPacket(BasePacket packet) {
         if (!inMediaThread()) {
             log.error("拒绝跨线程媒体发送，sessionId:{}", sessionId);
             return;
         }
         if (!closed && mediaPacketSender != null) mediaPacketSender.sendMediaPacket(packet);
     }

     /**
      * 移除已关闭消费者的所有 SSRC 映射，只在所属执行器内调用。
      *
      * @param consumer 已关闭消费者
      */
     public void removeConsumer(WebrtcConsumer consumer) {
         if (!inMediaThread()) {
             executeCleanupTask("移除消费者", () -> removeConsumer(consumer));
             return;
         }
         consumers.values().removeIf(value -> value == consumer);
         if (!closed) {
             // 旧 Consumer 的关闭只能停用它自己的版本，不能关闭同 MID 的新消费者。
             sessionEvent.getOutboundMediaContext().stopSendMediaLine(consumer.getMid(), consumer.getSsrcs()[0]);
         }
     }

     /**
      * @return 当前线程是否为所属媒体执行器线程
      */
     @Override
     public boolean inMediaThread() {
         return mediaExecutor.inEventLoop();
     }

     /**
      * @return 是否已停止接纳新任务
      */
     @Override
     public boolean isClosed() {
         return closed;
     }

     /**
      * @return 当前接管的媒体任务数量，包含正在执行的任务
      */
     public int getPendingPacketCount() {
         return pendingPackets.get();
     }

     /**
      * 投递不携带引用计数资源的控制任务，已接纳任务在关闭清理前完成。
      *
      * @param taskName 任务名称
      * @param task     非阻塞控制逻辑
      * @return 是否接纳
      */
     @Override
     public boolean executeMediaTask(String taskName, Runnable task) {
         return submitTask(taskName, task, () -> {
         }, false);
     }

     /**
      * 投递有界媒体任务；已接纳任务在关闭时跳过业务但始终执行清理。
      *
      * @param taskName 任务名称
      * @param task     业务逻辑
      * @param cleanup  接管资源的清理逻辑
      * @return 是否接管资源；拒绝时由调用方释放
      */
     @Override
     public boolean executePacketTask(String taskName, Runnable task, Runnable cleanup) {
         return submitTask(taskName, task, cleanup, true);
     }

     /**
      * 清理任务绕过过载限制，但仍与关闭任务保持提交顺序。
      *
      * @param taskName 清理名称
      * @param task     清理逻辑
      * @return 是否成功接纳
      */
     @Override
     public boolean executeCleanupTask(String taskName, Runnable task) {
         synchronized (submissionLock) {
             if (closed) {
                 return false;
             }
             try {
                 mediaExecutor.execute(() -> {
                     try {
                         task.run();
                     } catch (Exception e) {
                         log.warn("资源清理失败，sessionId:{}, task:{}", sessionId, taskName, e);
                     }
                 });
                 return true;
             } catch (RejectedExecutionException e) {
                 log.error("清理任务被拒绝，sessionId:{}, task:{}", sessionId, taskName, e);
                 return false;
             }
         }
     }

     /**
      * 原子完成队列额度检查与提交，为控制任务保留独立额度。
      *
      * @param taskName   任务名称
      * @param task       业务逻辑
      * @param cleanup    已接纳资源的清理逻辑
      * @param packetTask 是否属于媒体数据任务
      * @return 是否成功接纳
      */
     private boolean submitTask(String taskName, Runnable task, Runnable cleanup, boolean packetTask) {
         AtomicInteger pending = packetTask ? pendingPackets : pendingControls;
         int limit = packetTask ? 1024 : 256;
         synchronized (submissionLock) {
             if (closed || pending.get() >= limit) {
                 log.debug("会话关闭或队列已满，sessionId:{}, task:{}", sessionId, taskName);
                 return false;
             }
             pending.incrementAndGet();
             try {
                 mediaExecutor.execute(() -> {
                     try {
                         if (!packetTask || !closed) task.run();
                     } catch (Exception e) {
                         log.warn("会话任务失败，sessionId:{}, task:{}", sessionId, taskName, e);
                     } finally {
                         try {
                             cleanup.run();
                         } finally {
                             pending.decrementAndGet();
                         }
                     }
                 });
                 return true;
             } catch (RejectedExecutionException e) {
                 pending.decrementAndGet();
                 log.warn("会话任务被拒绝，sessionId:{}, task:{}", sessionId, taskName, e);
                 return false;
             }
         }
     }

     public interface SessionEvent {

//         MediaLineInfo onAddSendMediaLineInfo(MediaInfoType type, MediaLineInfo.Info info);

         OutboundMediaContext getOutboundMediaContext();

         InboundMediaContext getInboundMediaContext();
     }

 }
