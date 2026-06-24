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
         log.info("接收到一个sr");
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

        bitrateTracker.onPacket(nowNs, inbound.getPacketLength());
        byteCounter.onRtpPacket(inbound.getPacketLength(), rtp);
        sequenceTracker.onPacket(rtp.getSequenceNumber());

        RtpPayload payload = rtpPayloads.get(rtp.getPayloadType());
        if (payload != null) {
            jitterStats.setClockRate(payload.getClockRate());
            jitterStats.onRtpPacket(rtp.getTimestamp(), nowNs);
        }
    }


     /**
      * 将 NTP 64 位格式的时间戳转换为以纳秒为单位的时间。
      *
      * @param ntp64 一个 64 位的 NTP 时间戳，前 32 位表示秒，后 32 位表示小数部分。
      * @return 对应的以纳秒为单位的时间值。
      */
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
