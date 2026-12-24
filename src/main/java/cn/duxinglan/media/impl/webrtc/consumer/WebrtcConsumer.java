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
 package cn.duxinglan.media.impl.webrtc.consumer;

 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.core.consumer.Consumer;
 import cn.duxinglan.media.core.stream.MediaStreamControl;
 import cn.duxinglan.media.impl.context.OutboundMediaContext;
 import cn.duxinglan.media.impl.data.ExtensionData;
 import cn.duxinglan.media.impl.protocol.rtcp.*;
 import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.protocol.rtp.extension.RtpExtensionProfileFactory;
 import cn.duxinglan.media.impl.protocol.rtp.extension.RtpExtensionProfileSelector;
 import cn.duxinglan.media.impl.webrtc.extension.RtpHeaderExtensionRegistry;
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.protocol.rtp.payload.NegotiatedRtpPayload;
 import cn.duxinglan.media.impl.protocol.rtp.payload.RtpPayloadMapping;
 import cn.duxinglan.media.impl.protocol.rtp.payload.RedPayloadRewriter;
 import cn.duxinglan.media.impl.protocol.rtp.payload.RedParameters;
 import cn.duxinglan.media.impl.protocol.rtp.payload.RtpPayloadMappingBuilder;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import cn.duxinglan.media.impl.webrtc.rtcp.SenderReportSnapshot;
 import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo;
 import cn.duxinglan.media.impl.webrtc.stats.out.OutboundRtpStreamStats;
 import cn.duxinglan.sdp.entity.ssrc.SSRC;
 import io.netty.buffer.ByteBuf;
 import lombok.Getter;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.Nullable;
 import java.util.ArrayList;
 import java.util.List;
 import java.util.Map;
 import java.util.Optional;
 import java.util.concurrent.ConcurrentHashMap;
 import java.util.concurrent.atomic.AtomicBoolean;
 import cn.duxinglan.media.impl.webrtc.WebrtcSession;
 import cn.duxinglan.media.impl.webrtc.extension.OutboundRtpHeaderExtensionHandler.SendTiming;

 /**
  * 将路由后的媒体包转换为当前 WebRTC 会话协商的数据并发送给下行端点。
  */
 @Slf4j
 public class WebrtcConsumer implements Consumer {

     /** 无会话状态的扩展注册表，负责生成当前订阅媒体行的出站扩展。 */
     private final RtpHeaderExtensionRegistry rtpHeaderExtensionRegistry = RtpHeaderExtensionRegistry.standard();


     /** 下行无符号 32 位 SSRC，主媒体流排在首位。 */
     @Getter
     private final long[] ssrcs;

     private final ConsumerEvent consumerEvent;

     /**
      * 当前下行消费者所属的目标会话，供跨会话媒体任务投递使用。
      * 该引用在消费者生命周期内固定，不表示当前调用线程已进入会话执行器。
      */
     private final MediaSession ownerSession;

     private final OutboundMediaContext outboundMediaContext;

     /** 订阅会话内的媒体行 MID，停止后保留用于原位恢复。 */
     @Getter
     private final String mid;

     /** 源媒体流 PT 对应的格式快照，独立于后续本地 Offer 对 sendInfo 的更新。 */
     private Map<Integer, NegotiatedRtpPayload> sourcePayloads;

     /** 仅由目标会话执行器整体替换，未确认 Answer 前不允许转发。 */
     private RtpPayloadMapping payloadMapping = RtpPayloadMapping.EMPTY;


     /** 源会话的异步反馈入口，只在所属会话执行器中读写。 */
     private MediaStreamControl mediaStreamControl;
     /** 源会话推送的不可变 SR 时钟快照，只在所属会话执行器中读写。 */
     private SenderReportInfo.SenderClockSnapshot senderClockSnapshot;
     /** 跨线程关闭门闩，关闭后排队任务只释放资源。 */
     private final AtomicBoolean closed = new AtomicBoolean();

     private final Map<Long, OutboundRtpStreamStats> outboundRtpStream = new ConcurrentHashMap<>();


     private final OutboundMediaContext.OutboundMediaLineContext outboundMediaLineContext;


     private final RtpExtensionProfileSelector rtpExtensionProfileSelector;


     /**
      * 创建下行消费者，并保存所属会话以供后续投递媒体任务。
      *
      * @param outboundMediaContext 下行媒体协商上下文
      * @param mid 下行媒体行标识
      * @param consumerEvent 下行媒体包发送事件接收方
      * @param ownerSession 当前消费者所属的目标会话
      * @param sourcePayloads 源媒体流协商的载荷格式，独立于下行 Offer
      */
     public WebrtcConsumer(OutboundMediaContext outboundMediaContext, String mid,
                           ConsumerEvent consumerEvent, MediaSession ownerSession,
                           Map<Integer, NegotiatedRtpPayload> sourcePayloads) {
         this.ownerSession = ownerSession;
         this.outboundMediaContext = outboundMediaContext;
         this.mid = mid;
         this.outboundMediaLineContext = outboundMediaContext.getMediaLineContext(mid);
         this.consumerEvent = consumerEvent;
         // 挂载时源执行器会再确认一次最新格式，避免描述快照在异步创建期间过期。
         this.sourcePayloads = Map.copyOf(sourcePayloads);
         this.ssrcs = getInfo().orderedSsrcs();
         this.rtpExtensionProfileSelector = RtpExtensionProfileFactory.create(outboundMediaContext, outboundMediaLineContext);
         log.info("创建一个媒体消费者，发送的ssrc:{}", ssrcs[0]);
     }

     /**
      * 从源执行器接收不可变的 PT 快照，与同一源的 RTP 按提交顺序进入目标执行器。
      * @param payloads 发布媒体行当前已确认的不可变格式表
      */
     public void onSourcePayloads(Map<Integer, NegotiatedRtpPayload> payloads) {
         if (closed.get()) {
             return;
         }
         // 不在源线程直接修改映射，确保更新前排队的包仍使用旧的源格式。
         boolean submitted = ownerSession.executeMediaTask("更新源载荷格式", () -> {
             if (!closed.get()) {
                 sourcePayloads = Map.copyOf(payloads);
                 refreshPayloadMapping();
             }
         });
         if (!submitted) {
             // 队列拒绝后无法保证新 PT 的语义，禁止继续使用旧映射发送。
             log.warn("源载荷更新被拒绝，关闭订阅，sessionId={}, mid={}", ownerSession.getSessionId(), mid);
             close();
         }
     }

     /**
      * 在目标会话执行器中按最新源格式与下行 Answer 构建映射。
      * @throws IllegalArgumentException 协商快照的 PT 索引或编码参数类型错误时抛出
      */
     public void refreshPayloadMapping() {
         if (closed.get()) {
             return;
         }
         // 先撤销旧许可，异常或拒绝媒体行时保持停发。订阅创建时沿用源轨道的媒体类型。
         payloadMapping = RtpPayloadMapping.EMPTY;
         MediaInfoType type = outboundMediaLineContext.getMediaInfoType();
         Map<Integer, NegotiatedRtpPayload> targets = outboundMediaLineContext.getAcceptedSendPayloads();
         payloadMapping = RtpPayloadMappingBuilder.build(type, sourcePayloads, type, targets);
         // 只替换统计所需的下行格式，保留已发送的包数、字节数和时间戳。
         for (OutboundRtpStreamStats stats : outboundRtpStream.values()) {
             stats.setRtpPayloads(getInfo().getRtpPayloads());
         }
     }

     /**
      * 获取当前媒体行信息的发送信息。
      * <p>
      * 此方法返回一个 {@link MediaLineInfo.Info} 对象，该对象封装了与当前媒体
      * 发送相关的 SSRC 映射、SSRC 组以及 RTP 负载类型等配置信息。
      * 该信息通常用于媒体的下行传输配置。
      *
      * @return {@link MediaLineInfo.Info} 对象，包含媒体发送相关的配置信息
      */
     public MediaLineInfo.Info getInfo() {
         //这个类属于消费者，在项目的订阅中输入 从sfu向客户端发送的方向 所以这里默认取sendInfo
         return this.outboundMediaLineContext.getSendInfo();
     }


     /**
      * 为单个异步消费者创建独占的转发消息，不修改输入包或输入缓冲区索引。
      * 复制转发所需头字段、CSRC 和扩展字节，payload 取得一次独立引用及只读视图。
      * payload 底层内容仍与源包共享，源包及其他视图不得在投递后修改其字节。
      *
      * @param packet 调用期间有效且不被并发修改的上行 RTP 包
      * @param extensionData 已按扩展类型转换的上行扩展，允许为空
      * @return 独占的转发快照，由接收方调用 release 一次；创建失败时返回 null
      */
     private @Nullable RtpForwardingSnapshot createForwardingSnapshot(
             RtpPacket packet, @Nullable List<ExtensionData> extensionData) {
         ByteBuf retainedPayload = null;
         boolean completed = false;
         try {
             RtpPacket snapshotPacket = new RtpPacket();
             snapshotPacket.setVersion(packet.getVersion());
             snapshotPacket.setPadding(packet.getPadding());
             snapshotPacket.setMarker(packet.getMarker());
             snapshotPacket.setPayloadType(packet.getPayloadType());
             snapshotPacket.setSequenceNumber(packet.getSequenceNumber());
             snapshotPacket.setTimestamp(packet.getTimestamp());
             snapshotPacket.setSsrc(packet.getSsrc());
             snapshotPacket.getCsrcList().addAll(packet.getCsrcList());
             snapshotPacket.setCsrcCount((byte) snapshotPacket.getCsrcList().size());

             // 原始扩展头的 ID 不跨会话复用，下行会根据独立的扩展数据重新编码
             List<ExtensionData> copiedExtensions = new ArrayList<>();
             if (extensionData != null) {
                 for (ExtensionData extension : extensionData) {
                     copiedExtensions.add(new ExtensionData(
                             extension.type(), extension.length(), extension.data().clone()));
                 }
             }
             List<ExtensionData> snapshotExtensions = List.copyOf(copiedExtensions);

             // 最后取得 payload 引用，源入站包释放后转发消息仍持有有效数据
             retainedPayload = packet.getPayload().retainedDuplicate();
             snapshotPacket.setPayload(retainedPayload.asReadOnly());
             RtpForwardingSnapshot snapshot = new RtpForwardingSnapshot(snapshotPacket, snapshotExtensions);
             completed = true;
             return snapshot;
         } catch (RuntimeException e) {
             log.warn("创建RTP转发快照失败，sessionId:{}, mid:{}",
                     ownerSession.getSessionId(), mid, e);
             return null;
         } finally {
             // 构造未完成时引用尚未交给消息，必须回收
             if (!completed && retainedPayload != null) {
                 retainedPayload.release();
             }
         }
     }

     /**
      * 单个消费者独占的转发消息，不作为可并发修改的通用 RTP 包副本。
      * 提交成功后由目标任务释放，提交失败由提交方释放，二者只能执行一次。
      *
      * @param packet 转发头字段和持有一次引用的只读 payload，不含原始扩展头
      * @param extensionData 独立复制的扩展数据，仅供目标消费者读取
      */
     private record RtpForwardingSnapshot(RtpPacket packet, List<ExtensionData> extensionData) {

         /**
          * 释放消息持有的唯一 payload 引用；只允许调用一次，之后不得再访问消息数据。
          */
         private void release() {
             packet.getPayload().release();
         }
     }

     /**
      * 为目标会话取得独占引用并异步转发；不消费调用方的引用和索引。
      * @param packet 上游 RTP 包
      * @param extensionData 上游类型化扩展
      */
     @Override
     public void onRtpPacket(RtpPacket packet, List<ExtensionData> extensionData) {
         if (closed.get() || ownerSession.isClosed()) {
             return;
         }
         RtpForwardingSnapshot snapshot = createForwardingSnapshot(packet, extensionData);
         if (snapshot == null) {
             return;
         }
         boolean submitted = false;
         try {
             submitted = ownerSession.executePacketTask("转发RTP", () -> {
                 if (!closed.get()) {
                     handleRtpPacket(snapshot.packet(), snapshot.extensionData());
                 }
             }, snapshot::release);
         } finally {
             // 提交被拒时执行器未接管引用，由当前发送方释放。
             if (!submitted) {
                 snapshot.release();
             }
         }
     }

     /**
      * 在目标会话执行器内改写、统计并同步编码，返回前发送端不再依赖 payload。
      * @param packet 持有有效引用的 RTP 转发快照
      * @param extensionData 独立扩展副本
      */
     private void handleRtpPacket(RtpPacket packet, List<ExtensionData> extensionData) {
         // 仅查询已确认的 PT 表，未命中时不更新发送统计，外层任务仍释放快照。
         int targetPt = payloadMapping.targetPayloadType(packet.getPayloadType());
         if (targetPt == RtpPayloadMapping.UNMAPPED) {
             return;
         }
         RedParameters red = payloadMapping.redFormat(packet.getPayloadType());
         if (red == null) {
             sendMappedPacket(packet, extensionData, targetPt, packet.getPayload().slice());
             return;
         }
         // 每个订阅独立改写 RED 内部 PT，不能污染其他消费者共享的只读源载荷。
         Optional<ByteBuf> rewritten = RedPayloadRewriter.rewrite(packet.getPayload(), packet.getPadding() != 0,
                 red, payloadMapping);
         if (rewritten.isEmpty()) {
             log.debug("丢弃 RED 头或载荷关联无效的媒体包，mid={}, ssrc={}, seq={}",
                     mid, packet.getSsrc(), packet.getSequenceNumber());
             return;
         }
         ByteBuf payload = rewritten.get();
         try {
             sendMappedPacket(packet, extensionData, targetPt, payload);
         } finally {
             // 发送端同步完成编码，异常路径也释放本次订阅的独占副本。
             payload.release();
         }
     }

     /**
      * 同步生成下行 RTP，借用载荷至返回，不增加引用或释放调用方的缓冲区。
      * @param packet 来源转发快照
      * @param extensionData 只读扩展副本
      * @param targetPt 已确认的下行 PT
      * @param payload 原始切片或已重写的 RED 副本
      */
     private void sendMappedPacket(RtpPacket packet, List<ExtensionData> extensionData, int targetPt, ByteBuf payload) {
         RtpPacket rtpPacket = new RtpPacket();
         rtpPacket.setVersion(packet.getVersion());
         rtpPacket.setPadding(packet.getPadding());
         rtpPacket.setMarker(packet.getMarker());
         // 在统计和 SRTP 编码之前仅改写本订阅的副本，保留源序列号和时间戳。
         rtpPacket.setPayloadType(targetPt);
         rtpPacket.setSequenceNumber(packet.getSequenceNumber());
         rtpPacket.setTimestamp(packet.getTimestamp());
         rtpPacket.setSsrc(ssrcs[0]);
         rtpPacket.setPayload(payload);
         rtpPacket.getCsrcList().addAll(packet.getCsrcList());
         rtpPacket.setCsrcCount((byte) rtpPacket.getCsrcList().size());


         // 扩展元素通过 URI 匹配上下行 SDP，并替换为下行协商的 ID
         List<ExtensionElement> mappedElements = mapHeaderExtensions(extensionData, rtpPacket);


         Optional<RtpExtension> select = rtpExtensionProfileSelector.select(mappedElements);


         select.ifPresentOrElse(rtpExtension -> {
             rtpPacket.setExtension((byte) 1);
             rtpPacket.addExtension(rtpExtension);
         }, () -> rtpPacket.setExtension((byte) 0));


         OutboundRtpStreamStats outboundRtpStreamStats = outboundRtpStream.computeIfAbsent(rtpPacket.getSsrc(), ssrc -> new OutboundRtpStreamStats(ssrc, getInfo().getRtpPayloads()));
         outboundRtpStreamStats.onRtpPacket(rtpPacket);
         consumerEvent.onConsumerRtpPacket(rtpPacket);
     }


     /**
      * 将类型化源扩展交给注册表生成下行元素，不在消费者内判断具体类型。
      * @param extensionDataList 源媒体包扩展，允许为空；不修改输入数据
      * @param packet 已改写 PT 的下行包，仅读取头字段
      * @return 采用订阅端已确认 ID 和数据语义的扩展元素
      */
     private List<ExtensionElement> mapHeaderExtensions(List<ExtensionData> extensionDataList, RtpPacket packet) {
         // 使用已确认的下行 PT 获取时钟，在跨会话排队结束后才计算发送偏移。
         NegotiatedRtpPayload format = outboundMediaLineContext.getAcceptedSendPayloads().get(packet.getPayloadType());
         SendTiming timing = format == null ? null : new SendTiming(packet.getTimestamp(), format.clockRate(), senderClockSnapshot);
         return rtpHeaderExtensionRegistry.write(extensionDataList, outboundMediaLineContext, mid, timing);
     }


     /**
      * 将源会话反馈入口绑定到目标会话。
      * @param mediaStreamControl 源会话提供的异步控制入口
      */
     @Override
     public void addMediaStreamControl(MediaStreamControl mediaStreamControl) {
         if (!ownerSession.executeMediaTask("绑定媒体反馈", () -> {
             if (!closed.get()) this.mediaStreamControl = mediaStreamControl;
         })) close();
     }

     /**
      * 保存源会话主动发布的时钟，SR 生成不再跨线程读取源统计。
      * @param snapshot 不可变源时钟快照
      */
     @Override
     public void onSenderClockSnapshot(SenderReportInfo.SenderClockSnapshot snapshot) {
         ownerSession.executeMediaTask("更新源时钟", () -> {
             if (!closed.get()) senderClockSnapshot = snapshot;
         });
     }

     /** 停止接纳并在所属执行器中清理本地统计及会话映射。 */
     @Override
     public void close() {
         if (!closed.compareAndSet(false, true) && !ownerSession.inMediaThread()) {
             return;
         }
         Runnable cleanup = () -> {
             payloadMapping = RtpPayloadMapping.EMPTY;
             outboundRtpStream.clear();
             mediaStreamControl = null;
             senderClockSnapshot = null;
             if (ownerSession instanceof WebrtcSession webrtcSession) {
                 webrtcSession.removeConsumer(this);
             }
         };
         if (ownerSession.inMediaThread()) {
             cleanup.run();
         } else {
             ownerSession.executeCleanupTask("关闭消费者", cleanup);
         }
     }

     /** @return 是否已经停止接纳媒体数据 */
     @Override
     public boolean isClosed() { return closed.get() || ownerSession.isClosed(); }

     /**
      * 在目标会话处理反馈，源会话控制入口负责反向投递。
      * @param rtcpPacket 已解析的反馈包
      */
     @Override
     public void onRtcpPacket(RtcpPacket rtcpPacket) {
         if (closed.get()) return;
         if (rtcpPacket instanceof PsFbRtcpPacket psFbRtcpPacket) {
             if (psFbRtcpPacket.getPayloadType() == RtcpPayloadType.PSFB.value
                     && psFbRtcpPacket.getFmt() == 1
                     && this.mediaStreamControl != null) {
                 this.mediaStreamControl.onPLI();
             }
         }

     }

     /** @return 基于本地统计和已接收源时钟生成的 SR/SDES；尚未就绪时为空 */
     @Override
     public RtcpPacket[] generatedRtcp() {
         if (closed.get() || outboundRtpStream.isEmpty()) {
             return null;
         }
         Long mainSsrc = getMainSsrc();
         OutboundRtpStreamStats outboundRtpStreamStats = outboundRtpStream.get(mainSsrc);
         if (outboundRtpStreamStats == null || senderClockSnapshot == null) return null;
         SenderReportSnapshot senderReportSnapshot = outboundRtpStreamStats.generatedSenderReportSnapshot(senderClockSnapshot.ntp64(), senderClockSnapshot.rtpTimestamp());
         SenderReportRtcpPacket senderReportRtcpPacket = new SenderReportRtcpPacket();
         senderReportRtcpPacket.setVersion((byte) 2);
         senderReportRtcpPacket.setPadding((byte) 0);
         senderReportRtcpPacket.setRc(0);
         senderReportRtcpPacket.setPayloadType(RtcpPayloadType.SENDER_REPORT.value); // SR
         senderReportRtcpPacket.setLength((28 / 4) - 1);
         senderReportRtcpPacket.setSsrc(mainSsrc);

         senderReportRtcpPacket.setNtpSec((senderReportSnapshot.ntp64() >>> 32));
         senderReportRtcpPacket.setNtpFrac(senderReportSnapshot.ntp64() & 0xFFFFFFFFL);
         senderReportRtcpPacket.setRtpTimestamp(senderReportSnapshot.rtpTimestamp());
         senderReportRtcpPacket.setSenderPacketCount(senderReportSnapshot.senderPacketCount());
         senderReportRtcpPacket.setSenderOctetCount(senderReportSnapshot.senderOctetCount());

         //SDES
         SdesRtcpPacket sdesRtcpPacket = generatedSdes();
         if (sdesRtcpPacket == null) {
             // 只跳过当前轨道，避免无效 CNAME 中断其他订阅的报告。
             return null;
         }


         return new RtcpPacket[]{senderReportRtcpPacket, sdesRtcpPacket};
     }

     private Long getMainSsrc() {
         return ssrcs[0];
     }


     /**
      * 为当前下行主 SSRC 生成一个 CNAME 描述块。
      * @return 已计算报文长度的 SDES，源端缺少有效 CNAME 时为空
      */
     public @Nullable SdesRtcpPacket generatedSdes() {
         Long mainSsrc = getMainSsrc();
         SSRC ssrc = getInfo().getSsrcMap().get(mainSsrc);
         String cname = ssrc.getCname();
         // RFC 3550 第 6.5 节：CNAME 长度以无符号 8 位字节数表示。
         if (cname == null || cname.isEmpty()) {
             log.debug("跳过缺少 CNAME 的发送报告，ssrc={}", mainSsrc);
             return null;
         }
         CnameSdesItem cnameItem = new CnameSdesItem(cname);
         if (cnameItem.getLength() > 0xFF) {
             log.debug("跳过 CNAME 超长的发送报告，ssrc={}, bytes={}", mainSsrc, cnameItem.getLength());
             return null;
         }
         SdesRtcpPacket sdesRtcpPacket = new SdesRtcpPacket();
         sdesRtcpPacket.setVersion((byte) 2);
         sdesRtcpPacket.setPadding((byte) 0);
         sdesRtcpPacket.setSc((byte) 1);
         sdesRtcpPacket.setPayloadType(RtcpPayloadType.SDES.value);
         SdesChunk chunk = new SdesChunk(mainSsrc);
         chunk.addItem(cnameItem);
         sdesRtcpPacket.addChunk(chunk);
         // 在 SRTCP 分配缓冲区前确定长度，公共头不计入 length。
         sdesRtcpPacket.setLength(sdesRtcpPacket.calculateLength());
         return sdesRtcpPacket;
     }
 }
