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
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.rtcp.SenderReportSnapshot;
 import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo;
 import cn.duxinglan.media.impl.webrtc.stats.out.OutboundRtpStreamStats;
 import cn.duxinglan.sdp.entity.ssrc.SSRC;
 import lombok.Getter;
 import lombok.extern.slf4j.Slf4j;

 import java.util.ArrayList;
 import java.util.List;
 import java.util.Map;
 import java.util.Optional;
 import java.util.concurrent.ConcurrentHashMap;

 /**
  * 将路由后的媒体包转换为当前 WebRTC 会话协商的数据并发送给下行端点。
  */
 @Slf4j
 public class WebrtcConsumer implements Consumer {


     @Getter
     private final long[] ssrcs;

     private final ConsumerEvent consumerEvent;

     private final OutboundMediaContext outboundMediaContext;

     private final String mid;


     private MediaStreamControl mediaStreamControl;

     private final Map<Long, OutboundRtpStreamStats> outboundRtpStream = new ConcurrentHashMap<>();


     private final OutboundMediaContext.OutboundMediaLineContext outboundMediaLineContext;


     private final RtpExtensionProfileSelector rtpExtensionProfileSelector;


     public WebrtcConsumer(OutboundMediaContext outboundMediaContext, String mid, ConsumerEvent consumerEvent) {
         this.outboundMediaContext = outboundMediaContext;
         this.mid = mid;
         this.outboundMediaLineContext = outboundMediaContext.getMediaLineContext(mid);
         this.consumerEvent = consumerEvent;
         this.ssrcs = getInfo().getSsrcMap().keySet().stream()
                 .mapToLong(Long::longValue)
                 .toArray();
         this.rtpExtensionProfileSelector = RtpExtensionProfileFactory.create(outboundMediaContext, outboundMediaLineContext);
         log.info("创建一个媒体消费者，发送的ssrc:{}", ssrcs[0]);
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


     @Override
     public void onRtpPacket(RtpPacket packet, List<ExtensionData> extensionData) {
         RtpPacket rtpPacket = new RtpPacket();
         rtpPacket.setVersion(packet.getVersion());
         rtpPacket.setPadding(packet.getPadding());
         rtpPacket.setMarker(packet.getMarker());
         rtpPacket.setPayloadType(packet.getPayloadType());
         rtpPacket.setSequenceNumber(packet.getSequenceNumber());
         rtpPacket.setTimestamp(packet.getTimestamp());
         rtpPacket.setSsrc(ssrcs[0]);
         rtpPacket.setPayload(packet.getPayload().slice());
         rtpPacket.getCsrcList().addAll(packet.getCsrcList());
         rtpPacket.setCsrcCount((byte) rtpPacket.getCsrcList().size());


         // 扩展元素通过 URI 匹配上下行 SDP，并替换为下行协商的 ID
         List<ExtensionElement> mappedElements = mapHeaderExtensions(extensionData);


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
      * 根据扩展 URI 将上行元素 ID 映射为当前下行 SDP 中的 ID。
      * 未在上下行同时协商的扩展不会透传。
      *
      * @param packet 上行结构化 RTP 包
      * @return 使用下行 ID 的扩展元素
      */
     private List<ExtensionElement> mapHeaderExtensions(List<ExtensionData> extensionDataList) {
         List<ExtensionElement> mappedElements = new ArrayList<>();
         if (extensionDataList == null || extensionDataList.isEmpty()) {
             return mappedElements;
         }
         for (ExtensionData extensionData : extensionDataList) {
             outboundMediaLineContext.extensionTypeToExtensionId(extensionData.type()).ifPresent(id ->
                     mappedElements.add(new ExtensionElement(id,
                             extensionData.length(), extensionData.data())));
         }
         return mappedElements;
     }


     @Override
     public void addMediaStreamControl(MediaStreamControl mediaStreamControl) {
         this.mediaStreamControl = mediaStreamControl;
     }

     @Override
     public void onRtcpPacket(RtcpPacket rtcpPacket) {
         if (rtcpPacket instanceof PsFbRtcpPacket psFbRtcpPacket) {
             if (psFbRtcpPacket.getPayloadType() == RtcpPayloadType.PSFB.value
                     && psFbRtcpPacket.getFmt() == 1
                     && this.mediaStreamControl != null) {
                 this.mediaStreamControl.onPLI();
             }
         }

     }

     @Override
     public RtcpPacket[] generatedRtcp() {
         if (outboundRtpStream.isEmpty()) {
             return null;
         }
         Long mainSsrc = getMainSsrc();
         OutboundRtpStreamStats outboundRtpStreamStats = outboundRtpStream.get(mainSsrc);
         Optional<SenderReportInfo.SenderClockSnapshot> latestSenderClockSnapshot = mediaStreamControl.getLatestSenderClockSnapshot();
         if (latestSenderClockSnapshot.isEmpty()) {
             return null;
         }
         SenderReportInfo.SenderClockSnapshot senderClockSnapshot = latestSenderClockSnapshot.get();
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


         return new RtcpPacket[]{senderReportRtcpPacket, sdesRtcpPacket};
     }

     private Long getMainSsrc() {
         return ssrcs[0];
     }


     public SdesRtcpPacket generatedSdes() {
         Long mainSsrc = getMainSsrc();
         SSRC ssrc = getInfo().getSsrcMap().get(mainSsrc);
         String cname = ssrc.getCname();
         SdesRtcpPacket sdesRtcpPacket = new SdesRtcpPacket();
         sdesRtcpPacket.setVersion((byte) 2);
         sdesRtcpPacket.setPadding((byte) 0);
         sdesRtcpPacket.setSc((byte) 1);
         sdesRtcpPacket.setPayloadType(RtcpPayloadType.SDES.value);
         //TODO 这里要注意 需要动态计算
         sdesRtcpPacket.setLength((28 / 4) - 1);
         SdesChunk chunk = new SdesChunk(mainSsrc);
         CnameSdesItem cnameItem = new CnameSdesItem(cname);
         chunk.addItem(cnameItem);
         sdesRtcpPacket.addChunk(chunk);
         return sdesRtcpPacket;
     }
 }
