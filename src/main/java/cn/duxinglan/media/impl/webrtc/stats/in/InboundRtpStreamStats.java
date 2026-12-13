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
 package cn.duxinglan.media.impl.webrtc.stats.in;


 import cn.duxinglan.media.impl.webrtc.rtcp.ReceiverReportSnapshot;
 import cn.duxinglan.media.impl.webrtc.stats.*;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.SenderReportRtcpPacket;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import lombok.Data;
 import lombok.extern.slf4j.Slf4j;

 import java.util.Map;
 import java.util.Optional;

 /** 按上行 SSRC 维护接收序列、抖动、码率和 RTCP 报告信息。 */
 @Slf4j
 @Data
 public class InboundRtpStreamStats {


     private final long ssrc;
     /** 所属会话执行器更新的当前方向 PT 表，用于读取 RTP 时钟频率。 */
     private Map<Integer, RtpPayload> rtpPayloads;


     private final SequenceTracker sequenceTracker = new SequenceTracker();
     private final JitterStats jitterStats = new JitterStats();
     private final BitrateTracker bitrateTracker = new BitrateTracker();
     private final RtpByteCounter byteCounter = new RtpByteCounter();

     private final SenderReportInfo senderReportInfo = new SenderReportInfo();

     public InboundRtpStreamStats(long ssrc, Map<Integer, RtpPayload> rtpPayloads) {
         this.ssrc = ssrc;
         this.rtpPayloads = rtpPayloads;
     }

     /**
      * 处理接收到的 RTCP 发送者报告 (Sender Report) 数据包。
      *
      * @param sr 表示发送者报告 (Sender Report) 的 RTCP 数据包对象。
      *           包含发送端的统计信息和时间戳，用于网络质量监控和多媒体数据同步。
      */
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

     /**
      * 生成接收报告的快照，包括丢包信息、最大序列号、抖动及相应时间戳信息。
      *
      * @return ReceiverReportSnapshot 包含接收报告信息的快照实例：
      * - fractionLost: 丢包率（百分比）。
      * - cumulativeLost: 累计丢包数。
      * - extendedMaxSeq: 接收的扩展最大序列号。
      * - jitter: 抖动值。
      * - lsr: 最后发送报告的时间戳。
      * - dlsr: 从最后发送报告到当前的延迟时间。
      */
     public ReceiverReportSnapshot generatedReceiverReport() {

         SequenceTracker.SequenceReportSnapshot sequence =
                 sequenceTracker.createReceiverReportSnapshot();

         long lsr = 0;
         long dlsr = 0;

         Optional<SenderReportInfo.SenderClockSnapshot> latestSenderClockSnapshot = senderReportInfo.getLatestSenderClockSnapshot();
         if (latestSenderClockSnapshot.isPresent()) {
             SenderReportInfo.SenderClockSnapshot senderClockSnapshot = latestSenderClockSnapshot.get();
             lsr = senderClockSnapshot.lsr();
             long delayNs = System.nanoTime() - senderClockSnapshot.arrivalNs();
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
