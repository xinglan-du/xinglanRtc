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
 import cn.duxinglan.media.core.stream.MediaSink;
 import cn.duxinglan.media.impl.context.InboundMediaContext;
 import cn.duxinglan.media.impl.data.ExtensionData;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.*;
 import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.rtcp.ReceiverReportSnapshot;
 import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo;
 import cn.duxinglan.media.impl.webrtc.stats.in.InboundRtpStreamStats;
 import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import lombok.extern.slf4j.Slf4j;

 import java.util.ArrayList;
 import java.util.List;
 import java.util.Map;
 import java.util.Optional;
 import java.util.concurrent.ConcurrentHashMap;
 import java.util.concurrent.CopyOnWriteArrayList;

 /**
  * 接收上行 WebRTC 媒体包并将结构化 RTP 数据发布到媒体路由。
  */
 @Slf4j
 public class WebrtcProducer implements Producer {


     private final List<MediaSink> sinks = new CopyOnWriteArrayList<>();

     private final ProducerEvent producerEvent;

     private final Map<Long, InboundRtpStreamStats> inboundRtpStreams = new ConcurrentHashMap<>();

     private final InboundMediaContext inboundMediaContext;

     private final InboundMediaContext.InboundMediaLineContext inboundMediaLineContext;

     /**
      * 创建 WebRTC 上行生产者。
      *
      * @param producerEvent 生产者事件接收方
      */
     public WebrtcProducer(InboundMediaContext inboundMediaContext, InboundMediaContext.InboundMediaLineContext inboundMediaLineContext,
                           ProducerEvent producerEvent) {
         this.inboundMediaContext = inboundMediaContext;
         this.inboundMediaLineContext = inboundMediaLineContext;
         this.producerEvent = producerEvent;

         log.info("创建一个媒体生产者，接受的ssrc:{}", inboundMediaLineContext.getMainSsrc());
     }

     @Override
     public long[] getSsrc() {
         return inboundMediaLineContext.getAllSsrc();
     }

     @Override
     public void onRtpPacket(ChannelInRtpPacket channelInRtpPacket) {
         RtpPacket rtpPacket = channelInRtpPacket.getRtpPacket();
         InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.computeIfAbsent(rtpPacket.getSsrc(), aLong -> new InboundRtpStreamStats(aLong, inboundMediaLineContext.getInfo().getRtpPayloads()));
         inboundRtpStreamStats.onRtpPacket(channelInRtpPacket);
         rtcToMainPacket(rtpPacket);

         //这里要将扩展转换成不和id进行绑定的资源，方便后续业务对数据进行处理
         RtpExtension rtpExtension = rtpPacket.getRtpExtension();
         List<ExtensionData> extensionData = null;
         if (rtpExtension != null) {
             extensionData = convertExtensions(rtpExtension.getExtensionElements());
         }

         for (MediaSink sink : sinks) {
             sink.onRtpPacket(rtpPacket, extensionData);
         }
     }

     /**
      * 将扩展元素列表转换为扩展数据信息列表。
      * 此方法用于从提供的 {@code ExtensionElement} 对象中提取扩展信息，
      * 并通过上下文映射获取扩展类型，生成对应的 {@code ExtensionData} 对象。
      *
      * @param extensionElements 扩展元素的列表，每个元素包含扩展的标识、长度以及数据。
      * @return 包含扩展数据信息的列表，列表中的 {@code ExtensionData} 对象表示每个扩展的信息。
      * 如果扩展标识无法映射到有效的扩展类型，则该扩展元素会被跳过。
      */
     public List<ExtensionData> convertExtensions(List<ExtensionElement> extensionElements) {
         List<ExtensionData> extensionDataList = new ArrayList<>();
         for (ExtensionElement extensionElement : extensionElements) {
             inboundMediaLineContext.extensionIdToExtensionType(extensionElement.getId()).ifPresent(type -> {
                 extensionDataList.add(new ExtensionData(type, extensionElement.getLength(), extensionElement.getData()));
             });
         }
         return extensionDataList;

     }

     @Override
     public void onRtcpPacket(RtcpPacket rtcpPacket) {
         if (rtcpPacket instanceof SenderReportRtcpPacket senderReportRtcpPacket) {
             long ssrc = senderReportRtcpPacket.getSsrc();
             InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.computeIfAbsent(ssrc, aLong -> new InboundRtpStreamStats(aLong, inboundMediaLineContext.getInfo().getRtpPayloads()));
             inboundRtpStreamStats.onSenderReport(senderReportRtcpPacket);
         }
     }

     @Override
     public RtcpPacket generatedRtcp() {

         if (inboundRtpStreams.isEmpty()) {
             return null;
         }

         Long mainSsrc = getMainSsrc();
         InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.get(mainSsrc);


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


     @Override
     public void addSink(MediaSink sink) {
         sink.addMediaStreamControl(this);
         sinks.add(sink);


     }

     @Override
     public void removeSink(MediaSink sink) {
         sinks.remove(sink);
     }

     private RtpPacket rtcToMainPacket(RtpPacket rtpPacket) {
         int payloadType = rtpPacket.getPayloadType();
         RtpPayload rtpPayload = inboundMediaLineContext.getInfo().getRtpPayloads().get(payloadType);
         FmtpAttributes fmtp = rtpPayload.getFmtp();
         //这个是重传消息
         if (fmtp != null && fmtp.getAssociatedPayloadType() != null) {
             Integer associatedPayloadType = fmtp.getAssociatedPayloadType();
             rtpPacket.setPayloadType(associatedPayloadType);
             int seq = rtpPacket.getPayload().readUnsignedShort();
             rtpPacket.setSequenceNumber(seq);
             log.info("当前为重传消息：{},序列号为：{}", rtpPayload, rtpPacket.getSequenceNumber());
         }
         return rtpPacket;
     }

     @Override
     public void onPLI() {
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

     @Override
     public Optional<SenderReportInfo.SenderClockSnapshot> getLatestSenderClockSnapshot() {
         Long mainSsrc = getMainSsrc();
         InboundRtpStreamStats inboundRtpStreamStats = inboundRtpStreams.get(mainSsrc);
         if (inboundRtpStreamStats == null){
             return Optional.empty();
         }
         return inboundRtpStreamStats.getSenderReportInfo().getLatestSenderClockSnapshot();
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
