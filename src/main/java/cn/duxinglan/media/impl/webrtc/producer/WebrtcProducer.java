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
 package cn.duxinglan.media.impl.webrtc.producer;

 import cn.duxinglan.media.core.producer.Producer;
 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.core.stream.MediaSink;
 import cn.duxinglan.media.impl.context.InboundMediaContext;
 import cn.duxinglan.media.impl.data.ExtensionData;
 import cn.duxinglan.media.impl.webrtc.extension.InboundRtpHeaderExtensionResult;
 import cn.duxinglan.media.impl.webrtc.extension.RtpHeaderExtensionRegistry;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.*;
 import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.consumer.WebrtcConsumer;
 import cn.duxinglan.media.impl.webrtc.rtcp.ReceiverReportSnapshot;
 import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo;
 import cn.duxinglan.media.impl.webrtc.stats.in.InboundRtpStreamStats;
 import cn.duxinglan.media.impl.protocol.rtp.payload.NegotiatedRtpPayload;
 import cn.duxinglan.media.impl.protocol.rtp.payload.RtxParameters;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import lombok.extern.slf4j.Slf4j;
 import java.util.List;
 import java.util.Map;
 import java.util.Optional;
 import java.util.concurrent.ConcurrentHashMap;
 import java.util.concurrent.CopyOnWriteArrayList;
 import java.util.concurrent.CompletableFuture;
 import java.util.concurrent.CompletionStage;
 import java.util.concurrent.atomic.AtomicBoolean;

 /**
  * 接收上行 WebRTC 媒体包并将结构化 RTP 数据发布到媒体路由。
  */
 @Slf4j
 public class WebrtcProducer implements Producer {

     /** 无会话状态的扩展注册表，负责入站扩展校验和类型化转换。 */
     private final RtpHeaderExtensionRegistry rtpHeaderExtensionRegistry = RtpHeaderExtensionRegistry.standard();


     private final List<MediaSink> sinks = new CopyOnWriteArrayList<>();

     private final ProducerEvent producerEvent;
     /** 源会话，负责生产者统计、媒体订阅关系更新和反馈发送的串行调度。 */
     private final MediaSession ownerSession;
     /** 已发布的不可变源时钟，用于兼容只读快照查询，不暴露可变统计。 */
     private volatile SenderReportInfo.SenderClockSnapshot latestClock;
     /** PLI 合并门闩，避免反馈风暴挤占控制队列。 */
     private final AtomicBoolean pliPending = new AtomicBoolean();
     /** 生产者关闭状态，仅在所属执行器中读写。 */
     private boolean closed;

     private final Map<Long, InboundRtpStreamStats> inboundRtpStreams = new ConcurrentHashMap<>();

     private final InboundMediaContext inboundMediaContext;

     private final InboundMediaContext.InboundMediaLineContext inboundMediaLineContext;

     /**
      * 创建 WebRTC 上行生产者。
      *
      * @param inboundMediaContext 上行媒体上下文
      * @param inboundMediaLineContext 上行媒体行
      * @param producerEvent 生产者事件接收方
      * @param ownerSession 生产者所属源会话
      */
     public WebrtcProducer(InboundMediaContext inboundMediaContext, InboundMediaContext.InboundMediaLineContext inboundMediaLineContext,
                           ProducerEvent producerEvent, MediaSession ownerSession) {
         this.ownerSession = ownerSession;
         this.inboundMediaContext = inboundMediaContext;
         this.inboundMediaLineContext = inboundMediaLineContext;
         this.producerEvent = producerEvent;

         log.info("创建一个媒体生产者，接收的 SSRC:{}", inboundMediaLineContext.getMainSsrc());
     }

     /** @return 发布会话标识，与 MID 一起唯一标识源轨道 */
     public String getSourceSessionId() {
         return ownerSession.getSessionId();
     }

     /** @return 源会话内稳定的轨道 MID */
     public String getMid() {
         return inboundMediaLineContext.getMid();
     }

     @Override
     public long[] getSsrc() {
         return inboundMediaLineContext.getAllSsrc();
     }

     /**
      * 源会话确认同一轨道的格式变化后，主动更新统计时钟表和订阅映射。
      */
     public void refreshSourcePayloads() {
         MediaLineInfo.Info info = inboundMediaLineContext.getInfo();
         // SSRC 未变时保留序号、丢包和 RTCP 统计，抖动统计按下一包的实际时钟调整。
         for (InboundRtpStreamStats stats : inboundRtpStreams.values()) {
             stats.setRtpPayloads(info.getRtpPayloads());
         }
         // 与 onRtpPacket 在同一源执行器串行调用，不跨线程读取目标会话状态。
         for (MediaSink sink : sinks) {
             if (sink instanceof WebrtcConsumer consumer) {
                 consumer.onSourcePayloads(info.getNegotiatedPayloads());
             }
         }
     }

     /**
      * 在源会话中更新统计并向各消费者投递独立消息。
      * @param channelInRtpPacket 当前任务独占的入站 RTP 包；RTX 时消费 payload 前两个字节，
      *                           本方法不 retain 或 release 缓冲区
      */
     @Override
     public void onRtpPacket(ChannelInRtpPacket channelInRtpPacket) {
         if (closed) {
             return;
         }
         RtpPacket rtpPacket = channelInRtpPacket.getRtpPacket();
         // 身份扩展可拒绝整包，必须在统计及 RTX 状态处理前完成校验。
         RtpExtension rtpExtension = rtpPacket.getRtpExtension();
         InboundRtpHeaderExtensionResult extensionResult = rtpHeaderExtensionRegistry.read(
                 rtpExtension == null ? List.of() : rtpExtension.getExtensionElements(), inboundMediaLineContext);
         if (!extensionResult.packetAccepted()) {
             log.debug("入站扩展校验拒绝媒体包，mid:{}, ssrc:{}", getMid(), rtpPacket.getSsrc());
             return;
         }
         NegotiatedRtpPayload rtpPayload = inboundMediaLineContext.getInfo().getNegotiatedPayloads().get((int) rtpPacket.getPayloadType());
         // 未协商的 PT 无法确定编码格式，不能进入统计和转发流程。
         if (rtpPayload == null) {
             log.debug("丢弃未协商PT的媒体包，mid:{}, ssrc:{}, pt:{}",
                     getMid(), rtpPacket.getSsrc(), rtpPacket.getPayloadType());
             return;
         }
         if (rtpPayload.codecParameters() instanceof RtxParameters) {
             // RTX 载荷至少需要两个字节保存原始 RTP 序列号，避免后续读取越界。
             int length = rtpPacket.getPayload().readableBytes();
             // RFC 4588 第 4 节：填充不能作为原始序列号或媒体数据参与还原。
             int padding = rtpPacket.getPadding() == 0 || length == 0 ? 0
                     : rtpPacket.getPayload().getUnsignedByte(rtpPacket.getPayload().writerIndex() - 1);
             if ((rtpPacket.getPadding() != 0 && padding == 0) || length - padding <= 2) {
                 log.debug("丢弃原始序列号不足两字节的RTX媒体包，mid:{}, ssrc:{}, pt:{}",
                         getMid(), rtpPacket.getSsrc(), rtpPacket.getPayloadType());
                 return;
             }
         }
         InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.computeIfAbsent(rtpPacket.getSsrc(), aLong -> new InboundRtpStreamStats(aLong, inboundMediaLineContext.getInfo().getRtpPayloads()));
         inboundRtpStreamStats.onRtpPacket(channelInRtpPacket);
         // 先按重传 SSRC 统计，再使用协商已核实的主 PT 还原；RED 不消费原始序列号。
         if (rtpPayload.codecParameters() instanceof RtxParameters rtx) {
             restoreRtx(rtpPacket, rtx);
         }

         // 处理器已按上行协商去除扩展 ID 依赖，供订阅端使用各自的协商结果。
         List<ExtensionData> extensionData = extensionResult.extensions();

         for (MediaSink sink : sinks) {
             try {
                 sink.onRtpPacket(rtpPacket, extensionData);
             } catch (Exception e) {
                 log.warn("消费者投递失败，SSRC:{}", rtpPacket.getSsrc(), e);
             }
         }
     }

     /**
      * 通过注册表将入站扩展转换为类型化数据，兼容已有调用接口。
      * @param extensionElements 已解码元素，不修改输入；返回数据不共享输入字节数组
      * @return 校验通过的扩展数据；身份扩展拒绝整包时为空，网络入口另行检查整包许可
      */
     public List<ExtensionData> convertExtensions(List<ExtensionElement> extensionElements) {
         return rtpHeaderExtensionRegistry.read(extensionElements, inboundMediaLineContext).extensions();
     }

     /**
      * 在源会话接收 SR 并推送不可变时钟映射。
      * @param rtcpPacket 已解析的 RTCP 包
      */
     @Override
     public void onRtcpPacket(RtcpPacket rtcpPacket) {
         if (closed) return;
         if (rtcpPacket instanceof SenderReportRtcpPacket senderReportRtcpPacket) {
             long ssrc = senderReportRtcpPacket.getSsrc();
             InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.computeIfAbsent(ssrc, aLong -> new InboundRtpStreamStats(aLong, inboundMediaLineContext.getInfo().getRtpPayloads()));
             inboundRtpStreamStats.onSenderReport(senderReportRtcpPacket);
             if (ssrc == getMainSsrc()) {
                 inboundRtpStreamStats.getSenderReportInfo().getLatestSenderClockSnapshot().ifPresent(snapshot -> {
                     latestClock = snapshot;
                     for (MediaSink sink : sinks) sink.onSenderClockSnapshot(snapshot);
                 });
             }
         }
     }

     /** @return 所属执行器内生成的 RR，主媒体流尚无统计时为空 */
     @Override
     public RtcpPacket generatedRtcp() {

         if (inboundRtpStreams.isEmpty()) {
             return null;
         }

         Long mainSsrc = getMainSsrc();
         InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.get(mainSsrc);


         if (closed || inboundRtpStreamStats == null) return null;
         ReceiverReportSnapshot snapshot = inboundRtpStreamStats.generatedReceiverReport();
         ReceiverReportRtcpPacket receiverReportRtcpPacket = new ReceiverReportRtcpPacket();
         receiverReportRtcpPacket.setVersion((byte) 2);
         receiverReportRtcpPacket.setPadding((byte) 0);
         receiverReportRtcpPacket.setRc(1);
         receiverReportRtcpPacket.setLength(7);
         receiverReportRtcpPacket.setPayloadType(RtcpPayloadType.RECEIVER_REPORT.value);
         receiverReportRtcpPacket.setSsrc(1);
         ReceiverReportBlock receiverReportBlock = new ReceiverReportBlock();
         receiverReportBlock.setSourceSsrc(mainSsrc);
         receiverReportBlock.setFractionLost(snapshot.fractionLost());
         receiverReportBlock.setLost(snapshot.cumulativeLost());
         receiverReportBlock.setExtHighestSeq(snapshot.extendedMaxSeq());
         receiverReportBlock.setCycles(0);
         receiverReportBlock.setJitter(snapshot.jitter());
         receiverReportBlock.setLsr(snapshot.lsr());
         receiverReportBlock.setDlsr(snapshot.dlsr());
         receiverReportBlock.setDelaySeconds(0);
         receiverReportRtcpPacket.addReceiverReportBlock(receiverReportBlock);
         return receiverReportRtcpPacket;


     }


     /**
      * 在源会话挂载消费者，并同步已有时钟映射。
      * @param sink 目标消费者
      */
     @Override
     public void addSink(MediaSink sink) {
         addSinkAsync(sink);
     }

     /**
      * 在源会话完成挂载后返回确认，过载拒绝时通知 Router 回收绑定。
      * @param sink 目标消费者
      * @return 是否已挂载
      */
     @Override
     public CompletionStage<Boolean> addSinkAsync(MediaSink sink) {
         CompletableFuture<Boolean> result = new CompletableFuture<>();
         if (!ownerSession.executeMediaTask("挂载消费者", () -> {
             try {
                 if (closed || ownerSession.isClosed() || sink.isClosed()) {
                     sink.close();
                     result.complete(false);
                     return;
                 }
                 if (!sinks.contains(sink)) {
                     sink.addMediaStreamControl(this);
                     // 创建描述和实际挂载之间可能又完成了一次协商，首包前补发当前快照。
                     if (sink instanceof WebrtcConsumer consumer) {
                         consumer.onSourcePayloads(inboundMediaLineContext.getInfo().getNegotiatedPayloads());
                     }
                     if (sink.isClosed()) {
                         result.complete(false);
                         return;
                     }
                     if (latestClock != null) sink.onSenderClockSnapshot(latestClock);
                     sinks.add(sink);
                 }
                 result.complete(true);
             } catch (Exception e) {
                 sink.close();
                 log.warn("挂载消费者失败，sessionId:{}", ownerSession.getSessionId(), e);
                 result.completeExceptionally(e);
             }
         })) {
             sink.close();
             result.complete(false);
         }
         return result;
     }

     /**
      * 在源会话移除消费者。
      * @param sink 已取消的消费者
      */
     @Override
     public void removeSink(MediaSink sink) {
         ownerSession.executeCleanupTask("移除媒体接收端", () -> sinks.remove(sink));
     }

     /** 关闭源媒体流及全部下行接收端，仅由源会话执行器调用。 */
     public void close() {
         closed = true;
         for (MediaSink sink : sinks) sink.close();
         sinks.clear();
         inboundRtpStreams.clear();
         latestClock = null;
     }

     /** @return 当前调用是否位于源会话执行器 */
     public boolean inOwnerThread() { return ownerSession.inMediaThread(); }

     /** @return 源会话内创建的协商数据快照，不向目标会话暴露源可变对象 */
     public MediaLineInfo.Info copyInfo() {
         return inboundMediaLineContext.getInfo().snapshot();
     }

     /**
      * 异步获取媒体描述，只复制协商元数据，不复制密钥或媒体负载。
      * @return 可移交给目标会话的独立描述
      */
     public CompletionStage<MediaDescription> describeAsync() {
         CompletableFuture<MediaDescription> result = new CompletableFuture<>();
         if (!ownerSession.executeMediaTask("读取发布描述", () -> {
             try {
                 if (closed || ownerSession.isClosed()) {
                     result.completeExceptionally(new IllegalStateException("源会话已关闭"));
                     return;
                 }
                 result.complete(new MediaDescription(getMediaInfoType(), copyInfo(), getSourceSessionId(), getMid()));
             } catch (Exception e) {
                 log.warn("复制发布描述失败，sessionId:{}", ownerSession.getSessionId(), e);
                 result.completeExceptionally(e);
             }
         })) result.completeExceptionally(new IllegalStateException("源会话拒绝描述任务"));
         return result;
     }

     /**
      * 跨会话创建消费者所需的独占描述。
      * @param type 媒体类型
      * @param info 独立的协商数据副本，仅由接收方修改
      * @param sourceSessionId 发布会话标识
      * @param mid 发布会话内的 MID
      */
     public record MediaDescription(MediaInfoType type, MediaLineInfo.Info info, String sourceSessionId, String mid) { }

     /**
      * 将已协商的 RTX 还原为主媒体流包，RED 等其他关联载荷不能按 RTX 拆解。
      * @param rtpPacket 当前任务独占的入站包；RTX 时消费 payload 前两个字节
      * @param rtx 当前媒体行已确认的重传参数
      */
     private void restoreRtx(RtpPacket rtpPacket, RtxParameters rtx) {
         // 保存 RTX 报文头，便于与还原后的主媒体流包对照排查。
         long rtxSsrc = rtpPacket.getSsrc();
         int rtxPayloadType = rtpPacket.getPayloadType();
         int rtxSequenceNumber = rtpPacket.getSequenceNumber();
         // RFC 4588 第 4 节：RTX payload 前 16 位为原始 RTP 序列号。
         rtpPacket.setPayloadType(rtx.associatedPayloadType());
         rtpPacket.setSequenceNumber(rtpPacket.getPayload().readUnsignedShort());
         rtpPacket.setSsrc(inboundMediaLineContext.getMainSsrc());
         // 此日志只确认 RTX 还原完成，下行送达及解码结果需结合订阅端统计核对。
         log.debug("RTX还原为主媒体流包完成，mid:{}, rtxSsrc:{}, rtxPt:{}, rtxSeq:{}, mediaSsrc:{}, mediaPt:{}, originalSeq:{}",
                 getMid(), rtxSsrc, rtxPayloadType, rtxSequenceNumber,
                 rtpPacket.getSsrc(), rtpPacket.getPayloadType(), rtpPacket.getSequenceNumber());
     }

     /** 将跨会话 PLI 合并并投递回源会话。 */
     @Override
     public void onPLI() {
         if (!pliPending.compareAndSet(false, true)) return;
         if (!ownerSession.executeMediaTask("转发PLI", () -> {
             try {
                 if (!closed && !ownerSession.isClosed()) sendPli();
             } finally {
                 pliPending.set(false);
             }
         })) pliPending.set(false);
     }

     /** 在源会话中构造并同步发送 PLI。 */
     private void sendPli() {
         PsFbRtcpPacket psFbRtcpPacket = new PsFbRtcpPacket();
         psFbRtcpPacket.setVersion((byte) 2);
         psFbRtcpPacket.setPadding((byte) 0);
         psFbRtcpPacket.setFmt(1);
         psFbRtcpPacket.setPayloadType(RtcpPayloadType.PSFB.value);
         psFbRtcpPacket.setLength(2);
         psFbRtcpPacket.setSenderSsrc(1);
         psFbRtcpPacket.setMediaSsrc(inboundMediaLineContext.getMainSsrc());
         this.producerEvent.onRtcpPacket(new RtcpGroupPacket(psFbRtcpPacket));
     }

     /** @return 已发布的不可变时钟快照，不访问源统计的可变状态 */
     @Override
     public Optional<SenderReportInfo.SenderClockSnapshot> getLatestSenderClockSnapshot() {
         return Optional.ofNullable(latestClock);
     }

     private Long getMainSsrc() {
         return inboundMediaLineContext.getMainSsrc();
     }

     public MediaInfoType getMediaInfoType() {
         return inboundMediaLineContext.getMediaInfoType();
     }

     public MediaLineInfo.Info getInfo() {
         return inboundMediaLineContext.getInfo();
     }
 }
