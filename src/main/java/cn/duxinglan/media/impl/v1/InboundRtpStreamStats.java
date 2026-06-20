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
 package cn.duxinglan.media.impl.v1;


 import cn.duxinglan.media.impl.v1.stats.BitrateTracker;
 import cn.duxinglan.media.impl.v1.stats.JitterStats;
 import cn.duxinglan.media.impl.v1.stats.RtpByteCounter;
 import cn.duxinglan.media.impl.v1.stats.SequenceTracker;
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

     // RTCP SR
     private long lastSrNtp64;
     private long lastSrArrivalNs;
     private long baseRtpTs;
     private long baseNtpNs;
     private boolean hasSr = false;

     private final SequenceTracker sequenceTracker = new SequenceTracker();
     private final JitterStats jitterStats = new JitterStats();
     private final BitrateTracker bitrateTracker = new BitrateTracker();
     private final RtpByteCounter byteCounter = new RtpByteCounter();

     public InboundRtpStreamStats(long ssrc, Map<Integer, RtpPayload> rtpPayloads) {
         this.ssrc = ssrc;
         this.rtpPayloads = rtpPayloads;
     }

     public void onSenderReport(SenderReportRtcpPacket sr) {

         long ntp64 = ((sr.getNtpSec() & 0xFFFFFFFFL) << 32) | (sr.getNtpFrac() & 0xFFFFFFFFL);
         this.lastSrNtp64 = ntp64;
         this.lastSrArrivalNs = System.nanoTime();
         this.baseRtpTs = sr.getRtpTimestamp();
         this.baseNtpNs = ntp64ToNs(ntp64);
         this.hasSr = true;
     }

     public void onRtpPacket(ChannelInRtpPacket ch) {

         InboundPacket inbound = ch.getInboundPacket();
         RtpPacket rtp = ch.getRtpPacket();

         long nowNs = System.nanoTime();

         RtpPayload payload = rtpPayloads.get(rtp.getPayloadType());
         if (payload == null) {
             return;
         }
         jitterStats.setClockRate(payload.getClockRate());
         jitterStats.onRtpPacket(rtp.getTimestamp(), nowNs);
         sequenceTracker.onPacket(rtp.getSequenceNumber());
         bitrateTracker.onPacket(nowNs, inbound.getPacketLength());
         byteCounter.onRtpPacket(inbound.getPacketLength(), rtp);
     }


     private long ntp64ToNs(long ntp64) {
         long sec = (ntp64 >>> 32);
         long frac = (ntp64 & 0xFFFFFFFFL);

         return sec * 1_000_000_000L + (frac * 1_000_000_000L >>> 32);
     }


     @Override
     public String toString() {
         return "InboundRtpStreamStats{" +
                 "ssrc=" + ssrc +
                 ", lastSrNtp64=" + lastSrNtp64 +
                 ", lastSrArrivalNs=" + lastSrArrivalNs +
                 ", baseRtpTs=" + baseRtpTs +
                 ", baseNtpNs=" + baseNtpNs +
                 ", hasSr=" + hasSr +
                 ", sequenceTracker=" + sequenceTracker +
                 ", jitterStats=" + jitterStats +
                 ", bitrateTracker=" + bitrateTracker +
                 ", byteCounter=" + byteCounter +
                 '}';
     }
 }
