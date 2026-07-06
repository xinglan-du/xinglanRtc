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
 package cn.duxinglan.media.impl.webrtc.stats.out;


 import cn.duxinglan.media.impl.webrtc.rtcp.SenderReportSnapshot;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import lombok.Data;
 import lombok.extern.slf4j.Slf4j;

 import java.util.Map;

 @Slf4j
 @Data
 public class OutboundRtpStreamStats {

     private final long ssrc;
     private final Map<Integer, RtpPayload> rtpPayloads;

     private long packetCount;
     private long octetCount;

     // 当前最新 RTP timestamp
     private long rtpTimestamp;

     // ===== SR 时间锚点 =====
     private long baseNtp64;
     private long baseRtpTimestamp;

     // 当前媒体 clockRate（关键）
     private int clockRate = -1;

     public OutboundRtpStreamStats(long ssrc, Map<Integer, RtpPayload> rtpPayloads) {
         this.ssrc = ssrc;
         this.rtpPayloads = rtpPayloads;
     }

     /**
      * RTP 发送时调用
      */
     public void onRtpPacket(RtpPacket rtpPacket) {

         // 获取 payload 对应 clockRate
         RtpPayload payload = rtpPayloads.get(rtpPacket.getPayloadType());
         if (payload != null) {
             this.clockRate = payload.getClockRate();
         }

         // 初始化 SR 时间锚点
         if (packetCount == 0) {
             baseNtp64 = ntpNow64();
             baseRtpTimestamp = rtpPacket.getTimestamp();
         }

         this.rtpTimestamp = rtpPacket.getTimestamp();

         packetCount++;
         octetCount += rtpPacket.getPayload().readableBytes();
     }


     /**
      * NTP 时间（RFC标准）
      */
     private long ntpNow64() {

         long nowMs = System.currentTimeMillis();

         long sec = (nowMs / 1000) + 2208988800L;
         long ms = nowMs % 1000;

         long frac = (ms * 0x100000000L) / 1000;

         return (sec << 32) | (frac & 0xFFFFFFFFL);
     }

     public SenderReportSnapshot generatedSenderReportSnapshot() {
         long ntp64 = ntpNow64();
//         log.info("转换后的时间：{}", instant);
         return new SenderReportSnapshot(
                 ntp64,
                 rtpTimestamp,
                 packetCount,
                 octetCount
         );

     }

 }
