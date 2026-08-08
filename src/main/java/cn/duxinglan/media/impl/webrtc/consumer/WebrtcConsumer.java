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
 import cn.duxinglan.media.impl.protocol.rtcp.*;
 import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtensionUtils;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.rtcp.SenderReportSnapshot;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
 import cn.duxinglan.media.impl.webrtc.stats.out.OutboundRtpStreamStats;
 import cn.duxinglan.sdp.entity.ssrc.SSRC;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import lombok.Getter;
 import lombok.extern.slf4j.Slf4j;

 import java.util.ArrayList;
 import java.util.List;
 import java.util.Map;
 import java.util.concurrent.ConcurrentHashMap;

 /**
  * 将路由后的媒体包转换为当前 WebRTC 会话协商的数据并发送给下行端点。
  */
 @Slf4j
 public class WebrtcConsumer implements Consumer {


     @Getter
     private final MediaInfoType mediaInfoType;

     @Getter
     private final String mediaId;

     @Getter
     private final MediaLineInfo.Info info;

     @Getter
     private final long[] ssrcs;

     private final ConsumerEvent consumerEvent;


     /**
      * 当前下行媒体方向的 SDP Header Extension ID 映射。
      */
     private final Map<Integer, Extension> destinationExtensionMap;

     private MediaStreamControl mediaStreamControl;

     private final Map<Long, OutboundRtpStreamStats> outboundRtpStream = new ConcurrentHashMap<>();

     /**
      * 创建 WebRTC 下行消费者。
      *
      * @param mediaInfoType           媒体类型
      * @param mediaId                 媒体行标识
      * @param info                    当前下行媒体参数
      * @param destinationExtensionMap 下行 SDP Header Extension ID 映射
      * @param consumerEvent           下行报文事件接收方
      */
     public WebrtcConsumer(MediaInfoType mediaInfoType,
                           String mediaId,
                           MediaLineInfo.Info info,
                           Map<Integer, Extension> destinationExtensionMap,
                           ConsumerEvent consumerEvent) {
         this.mediaInfoType = mediaInfoType;
         this.mediaId = mediaId;
         this.info = info;
         this.destinationExtensionMap = Map.copyOf(destinationExtensionMap);
         this.consumerEvent = consumerEvent;
         this.ssrcs = this.info.getSsrcMap().keySet().stream()
                 .mapToLong(Long::longValue)
                 .toArray();
         log.info("创建一个媒体消费者，发送的ssrc:{}", ssrcs[0]);

     }

     /**
      * 将上行 RTP 包转换为当前下行会话使用的 SSRC 和扩展 ID。
      *
      * @param packet 上行结构化 RTP 包
      */
     @Override
     public void onRtpPacket(RtpPacket packet) {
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
         List<ExtensionElement> mappedElements = mapHeaderExtensions(packet);
         if (!mappedElements.isEmpty()) {
             int profile = RtpExtensionUtils.selectProfile(mappedElements);
             rtpPacket.addExtension(new RtpExtension(profile, mappedElements));
             rtpPacket.setExtension((byte) 1);
         } else {
             rtpPacket.setExtension((byte) 0);
         }


         OutboundRtpStreamStats outboundRtpStreamStats = outboundRtpStream.computeIfAbsent(rtpPacket.getSsrc(), ssrc -> new OutboundRtpStreamStats(ssrc, info.getRtpPayloads()));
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
     private List<ExtensionElement> mapHeaderExtensions(RtpPacket packet) {
         List<ExtensionElement> mappedElements = new ArrayList<>();
         RtpExtension rtpExtension = packet.getRtpExtension();
         for (ExtensionElement element : rtpExtension.getExtensionElements()) {
             //TODO 这里应该进行扩展的id判断 目前我只有1个先不进行判断啦
             mappedElements.add(new ExtensionElement(element.getId(),
                     element.getLength(), element.getData()));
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
         SenderReportSnapshot senderReportSnapshot = outboundRtpStreamStats.generatedSenderReportSnapshot();
         SenderReportRtcpPacket senderReportRtcpPacket = new SenderReportRtcpPacket();
         senderReportRtcpPacket.setVersion((byte) 2);
         senderReportRtcpPacket.setPadding((byte) 0);
         senderReportRtcpPacket.setRc(0);
         senderReportRtcpPacket.setPayloadType(RtcpPayloadType.SENDER_REPORT.value); // SR
         senderReportRtcpPacket.setLength((28 / 4) - 1);
         senderReportRtcpPacket.setSsrc(mainSsrc);

         senderReportRtcpPacket.setNtpSec((senderReportSnapshot.ntp64() >> 32));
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
         SSRC ssrc = info.getSsrcMap().get(mainSsrc);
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
