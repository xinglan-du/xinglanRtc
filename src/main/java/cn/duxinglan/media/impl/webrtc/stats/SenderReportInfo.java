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
 package cn.duxinglan.media.impl.webrtc.stats;


 import cn.duxinglan.media.impl.protocol.rtcp.SenderReportRtcpPacket;
 import lombok.Getter;
 import lombok.extern.slf4j.Slf4j;

 @Slf4j
 @Getter
 public class SenderReportInfo {

     /**
      * 最近一次 SR 的 NTP(64bit)
      */
     private long ntp64;

     /**
      * 最近一次 SR 的 RTP Timestamp
      */
     private long rtpTimestamp;

     /**
      * 本地收到 SR 的时间
      */
     private long arrivalNs;

     /**
      * NTP 转换后的 ns
      */
     private long ntpNs;

     /**
      * Sender Packet Count
      */
     private long senderPacketCount;

     /**
      * Sender Octet Count
      */
     private long senderOctetCount;

     /**
      * middle 32 bits of NTP
      */
     private long lsr;

     private boolean received;


     public void onSrInfo(SenderReportRtcpPacket senderReportRtcpPacket) {
         // 组装 64 位 NTP 时间戳
         this.ntp64 = ((senderReportRtcpPacket.getNtpSec() & 0xFFFFFFFFL) << 32)
                 | (senderReportRtcpPacket.getNtpFrac() & 0xFFFFFFFFL);
//         log.info("接收sec:{},接收frac:{},接受时间：{}", senderReportRtcpPacket.getNtpSec(), senderReportRtcpPacket.getNtpFrac(), ntp64);


         this.arrivalNs = System.nanoTime();               // SR 到达时刻（单调时钟）
         this.rtpTimestamp = senderReportRtcpPacket.getRtpTimestamp();
         this.ntpNs = ntp64ToNs(ntp64);                   // 转换为纳秒
         this.senderPacketCount = senderReportRtcpPacket.getSenderPacketCount();
         this.senderOctetCount = senderReportRtcpPacket.getSenderOctetCount();
         this.received = true;

         // LSR = middle 32 bits of NTP，用于 RR 中的 last SR timestamp
         this.lsr = (ntp64 >> 16) & 0xFFFFFFFFL;
     }

     // 工具方法：NTP 64 位 → 纳秒
     private long ntp64ToNs(long ntp64) {
         long sec = ntp64 >>> 32;                 // 高 32 位：秒
         long frac = ntp64 & 0xFFFFFFFFL;         // 低 32 位：小数部分
         return sec * 1_000_000_000L + ((frac * 1_000_000_000L) >>> 32);
     }
 }
