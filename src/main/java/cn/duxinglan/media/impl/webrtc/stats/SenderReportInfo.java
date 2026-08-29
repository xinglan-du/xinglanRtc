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
 import lombok.extern.slf4j.Slf4j;

 import java.util.Optional;
 import java.util.concurrent.atomic.AtomicReference;

 @Slf4j
 public class SenderReportInfo {

     private final AtomicReference<SenderClockSnapshot> latestSnapshot = new AtomicReference<>();

     public void onSrInfo(SenderReportRtcpPacket senderReportRtcpPacket) {
         long ntp64 = ((senderReportRtcpPacket.getNtpSec() & 0xFFFFFFFFL) << 32)
                 | (senderReportRtcpPacket.getNtpFrac() & 0xFFFFFFFFL);

         long arrivalNs = System.nanoTime();

         SenderClockSnapshot snapshot = new SenderClockSnapshot(
                 ntp64,
                 senderReportRtcpPacket.getRtpTimestamp(),
                 arrivalNs,
                 senderReportRtcpPacket.getSenderPacketCount(),
                 senderReportRtcpPacket.getSenderOctetCount()
         );

         latestSnapshot.set(snapshot);
         log.debug("接收SR: {}", snapshot);

     }



     public Optional<SenderClockSnapshot> getLatestSenderClockSnapshot() {
         return Optional.ofNullable(latestSnapshot.get());
     }

     public record SenderClockSnapshot(
             long ntp64,
             long rtpTimestamp,
             long arrivalNs,
             long senderPacketCount,
             long senderOctetCount
     ) {

         public long lsr() {
             return (ntp64 >>> 16) & 0xFFFFFFFFL;
         }

         public long ntpEpochNanos() {
             long seconds = ntp64 >>> 32;
             long fraction = ntp64 & 0xFFFFFFFFL;
             return seconds * 1_000_000_000L
                     + ((fraction * 1_000_000_000L) >>> 32);
         }
     }
 }
