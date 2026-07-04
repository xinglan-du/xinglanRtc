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
 package cn.duxinglan.media.impl.v1.stats;


 import cn.duxinglan.media.impl.webrtc.rtcp.ReceiverReportSnapshot;
 import cn.duxinglan.media.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.protocol.rtcp.SenderReportRtcpPacket;
 import cn.duxinglan.media.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import lombok.Data;
 import lombok.extern.slf4j.Slf4j;

 import java.util.Map;

 @Slf4j
 @Data
 public class InboundRtpStreamStats {


     private final long ssrc;
     private final Map<Integer, RtpPayload> rtpPayloads;


     private final SequenceTracker sequenceTracker = new SequenceTracker();
     private final JitterStats jitterStats = new JitterStats();
     private final BitrateTracker bitrateTracker = new BitrateTracker();
     private final RtpByteCounter byteCounter = new RtpByteCounter();

     private final SenderReportInfo senderReportInfo = new SenderReportInfo();

     public InboundRtpStreamStats(long ssrc, Map<Integer, RtpPayload> rtpPayloads) {
         this.ssrc = ssrc;
         this.rtpPayloads = rtpPayloads;
     }

     public void onSenderReport(SenderReportRtcpPacket sr) {
         log.debug("接收到一个sr");
         senderReportInfo.onSrInfo(sr);
     }

     public void onRtpPacket(ChannelInRtpPacket ch) {

         InboundPacket inbound = ch.getInboundPacket();
         RtpPacket rtp = ch.getRtpPacket();

         long nowNs = System.nanoTime();

         bitrateTracker.onPacket(nowNs, inbound.getPacketLength());
         byteCounter.onRtpPacket(inbound.getPacketLength(), rtp);
         sequenceTracker.onPacket(rtp.getSequenceNumber());

         RtpPayload payload = rtpPayloads.get(rtp.getPayloadType());
         if (payload != null) {
             jitterStats.setClockRate(payload.getClockRate());
             jitterStats.onRtpPacket(rtp.getTimestamp(), nowNs);
         }
     }


     @Override
     public String toString() {
         return "InboundRtpStreamStats{" +
                 "ssrc=" + ssrc +
                 ", sequenceTracker=" + sequenceTracker +
                 ", jitterStats=" + jitterStats +
                 ", bitrateTracker=" + bitrateTracker +
                 ", byteCounter=" + byteCounter +
                 '}';
     }

     public ReceiverReportSnapshot onGeneratedReceiverReport() {

         SequenceTracker.SequenceReportSnapshot sequence =
                 sequenceTracker.createReceiverReportSnapshot();

         long lsr = 0;
         long dlsr = 0;

         if (senderReportInfo.isReceived()) {
             lsr = senderReportInfo.getLsr();

             long delayNs = System.nanoTime() - senderReportInfo.getArrivalNs();

             dlsr = (delayNs * 65536L) / 1_000_000_000L;
         }

         return new ReceiverReportSnapshot(
                 sequence.fractionLost(),
                 sequence.cumulativeLost(),
                 sequence.extendedMaxSeq(),
                 Math.round(jitterStats.getJitter()),
                 lsr,
                 dlsr
         );
     }
 }
