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
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.Nullable;

 import java.util.*;
 import java.util.concurrent.ConcurrentHashMap;

 /**
  * 表示一个 WebRTC 会话的实现类。
  * 该类负责处理媒体会话中的生产者和消费者之间的交互，
  * 并提供会话中相关媒体流和信令的管理。
  * 一个session代表的是一个客户端，一个客户端可以有多个生产者和消费者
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
      * 用于同步访问会话中的生产者和消费者集合。
      */
     private final Object lock = new Object();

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
      * 表示会话事件的接口，用于在处理会话中媒体线路添加或修改时的事件回调。
      * <p>
      * 该字段是不可变的，用于管理和触发会话中的相关事件操作。
      * 它是 WebrtcSession 类的关键依赖，在某些操作（如添加或转换媒体线路信息）中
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


     private final Timer timer;


     private final TimerTask receiverReportTimerTask = new TimerTask() {
         @Override
         public void run() {
             //执行发送SR/RR消息
             log.debug("定时调度执行RR的发送命令,当前对象地址:{}", WebrtcSession.this);
             sendReceiverReport();
         }
     };

     private final TimerTask sendSenderTimerTask = new TimerTask() {
         @Override
         public void run() {
             //执行发送SR/RR消息
             log.debug("定时调度执行SR的发送命令,当前对象地址:{}", WebrtcSession.this);
             sendSenderReport();
         }
     };


     private void sendReceiverReport() {
         List<RtcpPacket> rtcpPackets = new ArrayList<>();
         //对于服务器生产者是接受数据的发送RR
         Collection<Producer> uniqueProducers = new HashSet<>(producers.values());

         for (Producer value : uniqueProducers) {
             RtcpPacket rtcpPacket = value.generatedRtcp();
             if (rtcpPacket != null) {
                 rtcpPackets.add(rtcpPacket);
             }
         }

         if (!rtcpPackets.isEmpty()) {
             if (channelContext != null) {
                 channelContext.send(new RtcpGroupPacket(rtcpPackets.toArray(new RtcpPacket[]{})));
             }
         }
     }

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
             if (channelContext != null) {
                 channelContext.send(new RtcpGroupPacket(rtcpPackets.toArray(new RtcpPacket[]{})));
             }
         }
     }


     public WebrtcSession(SessionEvent sessionEvent) {
         this.sessionEvent = sessionEvent;
         timer = new Timer();
         //每秒执行一次sr或rr的反馈报告
         timer.schedule(receiverReportTimerTask, 2000, 1000);
         timer.schedule(sendSenderTimerTask, 3000, 1000);

     }


     @Override
     public String getSessionId() {
         return sessionId;
     }

     @Override
     public void onRtpPacket(ChannelInRtpPacket rtpPacket) {
         log.debug("接收到rtp包，当前对象地址:{}", this);
         long ssrc = rtpPacket.getRtpPacket().getSsrc();
         producers.computeIfPresent(ssrc, (_, producer) -> {
             producer.onRtpPacket(rtpPacket);
             return producer;
         });
     }


     @Override
     public void onRtcpPacket(List<RtcpPacket> rtcpPackets) {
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

     @Override
     public void release() {

     }


     @Override
     public void addRouter(Router router) {
         this.router = router;
         router.subscribe(sessionId, this);
         synchronized (lock) {
             for (Producer value : producers.values()) {
                 router.publish(sessionId, value);
             }
         }
     }

     @Override
     public void addChannelContext(ChannelContext channelContext) {
         this.channelContext = channelContext;
     }

     @Override
     public void removeChannelContext(ChannelContext channelContext) {
         if (this.channelContext == channelContext) {
             this.channelContext = null;
         }
     }


     /**
      * 处理解析后的媒体线路信息。
      * 针对上行媒体流创建 {@link WebrtcProducer} 实例，并将其与相应的 SSRC 进行映射。
      *
      * @param mediaContext 媒体上下文对象，包含入站和出站媒体的元数据及配置信息。
      *                     用于获取入站媒体上下文及相关媒体线路数据。
      */
     public void onMediaLinesParsed(MediaContext mediaContext) {

         //在这里需要将客户端上行的媒体进行处理，对于sfu来说属于上行

         InboundMediaContext inboundMediaContext = mediaContext.getInboundMediaContext();

         Collection<InboundMediaContext.InboundMediaLineContext> inboundMediaLines = inboundMediaContext.getInboundMediaLines();

         for (InboundMediaContext.InboundMediaLineContext inboundMediaLineContext : inboundMediaLines) {
             long mainSsrc = inboundMediaLineContext.getMainSsrc();
             if (producers.containsKey(mainSsrc)) {
                 continue;
             }
             WebrtcProducer webrtcProducer = new WebrtcProducer(inboundMediaContext, inboundMediaLineContext, this);
             producers.put(mainSsrc, webrtcProducer);

             synchronized (lock) {
                 if (router != null) {
                     router.publish(sessionId, webrtcProducer);
                 }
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
         if (mediaStream instanceof WebrtcProducer webrtcProducer) {
             MediaInfoType mediaInfoType = webrtcProducer.getMediaInfoType();
             MediaLineInfo.Info readInfo = webrtcProducer.getInfo();
             OutboundMediaContext outboundMediaContext = sessionEvent.getOutboundMediaContext();

             String mid = outboundMediaContext.addSendMediaLineInfo(mediaInfoType, transformedInfo(readInfo));

//             MediaLineInfo mediaLineInfo = sessionEvent.onAddSendMediaLineInfo(mediaInfoType, transformedInfo(readInfo));
             WebrtcConsumer webrtcConsumer = new WebrtcConsumer(outboundMediaContext, mid, this);
             long[] ssrcs = webrtcConsumer.getSsrcs();
             for (long ssrc : ssrcs) {
                 consumers.put(ssrc, webrtcConsumer);
             }
             return webrtcConsumer;
         }

         return null;
     }


     /**
      * 将输入的媒体线路信息对象转换为新的媒体线路信息对象，修改其 SSRC 和 SSRC 组信息。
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

     @Override
     public void onConsumerRtpPacket(BasePacket packet) {
         if (channelContext != null) {
             channelContext.send(packet);
         }
     }

     @Override
     public void onRtcpPacket(BasePacket packet) {
         if (channelContext != null) {
             channelContext.send(packet);
         }
     }

     public interface SessionEvent {

//         MediaLineInfo onAddSendMediaLineInfo(MediaInfoType type, MediaLineInfo.Info info);

         OutboundMediaContext getOutboundMediaContext();

         InboundMediaContext getInboundMediaContext();
     }

 }
