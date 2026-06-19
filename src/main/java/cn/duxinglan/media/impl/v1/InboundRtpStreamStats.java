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


 import cn.duxinglan.media.impl.v1.stats.JitterStats;
 import cn.duxinglan.media.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.protocol.rtcp.SenderReportRtcpPacket;
 import cn.duxinglan.media.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import lombok.Data;
 import lombok.extern.slf4j.Slf4j;

 import java.util.LinkedHashSet;
 import java.util.Map;

 @Slf4j
 @Data
 public class InboundRtpStreamStats {

     private static final long RTP_SEQ_MOD = 1L << 16;

     private final long ssrc;


     private final Map<Integer, RtpPayload> rtpPayloads;

     /**
      * 表示接收到的最近一次发送者报告中NTP时间戳的中间32位部分。
      * 该字段用于记录发送者报告中的时间戳信息，以便后续计算和分析。
      * 对应NTP时间戳的中间32位，包含秒的小数部分。
      */
     private long lastSr;

     /**
      * 表示接收到的最近一次发送者报告（Sender Report）时的系统时间戳，单位为纳秒。
      * 该字段用于记录发送者报告到达时的高精度系统时间，以便进行定时分析或同步计算。
      */
     private long lastSrArrivalNs;

     /**
      * 表示RTP流的基础时间戳值，用于记录与接收到的发送者报告中的RTP时间戳相关的初始基准值。
      * 该字段在接收到首个发送者报告（Sender Report）时被初始化，
      * 后续可用于进行时间同步计算或分析相关的RTP流时间信息。
      */
     private long baseRtpTs;

     /**
      * 表示RTP流的基础NTP时间戳值，单位为纳秒。
      * 该字段用于记录与接收到的发送者报告（Sender Report）相关的初始基准NTP时间戳。
      * 在接收到首个发送者报告时，该字段被初始化为发送者报告中的完整NTP时间戳（包括秒和秒的小数部分）。
      * 后续可用于分析时间同步和计算与RTP时间戳的对应关系。
      */
     private long baseNtpNs;


     private boolean hasSr = false;


     // -------------------------
     // seq tracking
     // -------------------------


     // -------------------------
     // bitrate
     // -------------------------

     private long bitrateWindowStartMs = 0;
     private long bitrateWindowBytes;

     private long bitrateBps;


     /**
      * 表示从远程发送端接收到的RTP数据包的累计数量。
      * <p>
      * 该字段用于记录自连接建立以来接收端成功接收到的所有RTP数据包总数，
      * 包括可能重复的包，但不包括丢失的包。
      * 它通常用于统计和分析RTP数据包的接收情况，帮助评估网络传输质量。
      */
     private long packetsReceived = 0;


     /**
      * 表示接收到的RTP数据包的累计总字节数。
      * <p>
      * 该字段用于记录自连接建立以来接收端成功接收的所有RTP数据包的总字节数，
      * 包括所有数据包的有效负载和报头的字节大小总和。
      * 它通常用于统计接收到的数据量，帮助评估网络吞吐量和数据传输性能。
      */
     private long bytesReceived = 0;

     /**
      * 表示接收到的有效负载字节数。
      * 该字段记录从远端接收到的 RTP 有效负载数据的总字节数，
      * 不包括 RTP 头部、填充字节等其他开销部分。
      * 用于统计和分析网络传输中接收数据的情况。
      */
     private long payloadBytesReceived = 0;

     /**
      * 表示接收到的RTP流中RTP包头的总字节数。
      * 用于跟踪统计接收流中包含的 RTP 数据包头信息大小。
      */
     private long headerBytesReceived = 0;

     /**
      * 表示接收到的RTP数据包的最高扩展序列号。
      * 扩展序列号是通过将接收到的RTP序列号扩展到一个更大的范围以处理序列号回绕问题得到的。
      * 该值初始设置为-1，表示尚未接收到任何有效的RTP数据包。
      */
     private long highestExtendedSeq = -1;

     /**
      * 储存基准扩展序列号，用于计算接收到的RTP数据包的扩展序列号。
      * <p>
      * 该变量初始值为-1，标识尚未设置有效的基准扩展序列号。
      * 在调用相关方法的过程中，基准扩展序列号会被更新以支持扩展序列号的正确计算。
      * <p>
      * 此值对于分析RTP流的丢包、重传、乱序等行为具有重要意义。
      */
     private long baseExtendedSeq = -1;

     /**
      * 记录接收到的重复RTP数据包的总数量。
      * <p>
      * 该变量用于统计在接收RTP数据流时重复接收的数据包数量。当接收到一个具有
      * 相同序列号的RTP数据包时，该数据包会被视为重复包，并更新该统计值。
      * <p>
      * 此统计信息对评估网络传输质量和识别可能的网络问题（如包重复或
      * 不必要的重传）具有重要意义。
      */
     private long duplicatePackets = 0;


     /**
      * 存储丢失的扩展序列号集合。
      * <p>
      * 该集合采用有序的方式记录丢失的扩展序列号，确保序列号按照插入顺序维护。
      * 用于跟踪接收到的RTP包中的丢失序列号以便后续分析。
      */
     private final LinkedHashSet<Long> missingSet = new LinkedHashSet<>(); // 丢失扩展序列号

     /**
      * 表示接收到的乱序RTP数据包的数量。
      * <p>
      * 该变量用于统计和记录在接收RTP数据包时出现乱序的总数，为流媒体分析、调试以及网络质量评估提供支持。
      * 乱序的数据包是指按照序列号判断的到达顺序与其发送顺序不一致的RTP数据包。
      */
     private long outOfOrderPackets = 0;

     private long firstPacketTimeMs = 0;

     private long lastPacketTimeMs = 0;


     private final JitterStats jitterStats = new JitterStats();


     public InboundRtpStreamStats(long ssrc, Map<Integer, RtpPayload> rtpPayloads) {
         this.ssrc = ssrc;
         this.rtpPayloads = rtpPayloads;
     }


     public void onRtcpPacket(RtpPacket rtpPacket) {
//         packetsReceived++;
     }


     public void onSenderReport(SenderReportRtcpPacket senderReportRtcpPacket) {
         this.lastSr = ((senderReportRtcpPacket.getNtpSec() & 0xFFFF) << 16) | ((senderReportRtcpPacket.getNtpFrac() >> 16) & 0xFFFF);
         this.lastSrArrivalNs = System.nanoTime();
         long ntpSec = senderReportRtcpPacket.getNtpSec();
         long ntpFrac = senderReportRtcpPacket.getNtpFrac();
         this.baseRtpTs = senderReportRtcpPacket.getRtpTimestamp();
         this.baseNtpNs = ntpSec * 1_000_000_000L + ((ntpFrac & 0xFFFFFFFFL) * 1_000_000_000L >>> 32);
         this.hasSr = true;

     }

     public void onRtpPacket(ChannelInRtpPacket channelInRtpPacket) {
         InboundPacket inboundPacket = channelInRtpPacket.getInboundPacket();
         RtpPacket rtpPacket = channelInRtpPacket.getRtpPacket();
         int payloadType = rtpPacket.getPayloadType();
         RtpPayload rtpPayload = rtpPayloads.get(payloadType);
         jitterStats.setClockRate(rtpPayload.getClockRate());
         jitterStats.onRtpPacket(rtpPacket.getTimestamp());

         //计算接收到包的当前大小
         bytesReceived += inboundPacket.getPacketLength();

         long now = System.currentTimeMillis();

         if (bitrateWindowStartMs == 0) {
             bitrateWindowStartMs = now;
         }

         if (firstPacketTimeMs == 0) {
             firstPacketTimeMs = now;
         }

         lastPacketTimeMs = now;

         bitrateWindowBytes += inboundPacket.getPacketLength();

         long elapsed = now - bitrateWindowStartMs;

         if (elapsed >= 1000) {

             bitrateBps =
                     (bitrateWindowBytes * 8 * 1000)
                             / elapsed;

             bitrateWindowBytes = 0;
             bitrateWindowStartMs = now;
         }


         //负载的大小
         payloadBytesReceived += rtpPacket.getPayload().readableBytes();
         //包头的大小
         headerBytesReceived += rtpPacket.getHeaderLength();
         //如果是第一个包子保存当前包为基础大序列号
         if (baseExtendedSeq == -1) {
             baseExtendedSeq = rtpPacket.getSequenceNumber();
             highestExtendedSeq = baseExtendedSeq;
             packetsReceived++;
             return;
         }


         long extendedSeq = extendToNearestCycle(
                 rtpPacket.getSequenceNumber(),
                 highestExtendedSeq);

         if (extendedSeq > highestExtendedSeq) {
             packetsReceived++;
             for (long missing = highestExtendedSeq + 1; missing < extendedSeq; missing++) {
                 log.info("添加丢失数据包");
                 missingSet.add(missing);
             }
             highestExtendedSeq = extendedSeq;
         } else {
             log.debug("接收到乱序包:{}", rtpPacket.getSequenceNumber());
             // 收到乱序包，若此前标记过丢失则移除
             if (missingSet.remove(extendedSeq)) {
                 packetsReceived++;
                 outOfOrderPackets++;
             } else {
                 duplicatePackets++;
             }
         }

//         log.info("当前的数据包：{};目前接受的最大数据包:{}；当前的cycles:{}", rtpPacket.getSequenceNumber(), getMaxSeq(), getRolloverCount());
//         log.info("当前丢失率为:{}；丢包率为：{}", getPacketsLost(), getLossRate());
//         log.info("当前最大的seq:{},接收到数据包:{};总共接受数据：{};媒体数据长度：{};头部长度：{}", getMaxSeq(), packetsReceived, bytesReceived, payloadBytesReceived, headerBytesReceived);
     }


     private long extendToNearestCycle(int seq16, long referenceExtendedSeq) {
         int referenceSeq16 = (int) (referenceExtendedSeq & 0xFFFF);
         long diff = seq16 - referenceSeq16;
         if (diff > (RTP_SEQ_MOD / 2 - 1)) {
             diff -= RTP_SEQ_MOD;
         } else if (diff < -(RTP_SEQ_MOD / 2)) {
             diff += RTP_SEQ_MOD;
         }
         return referenceExtendedSeq + diff;
     }


     /**
      * 获取丢失的RTP数据包数量。
      * <p>
      * 根据期望接收的数据包数量和实际接收到的数据包数量计算丢失的数据包总数。
      * 如果实际丢失数据包数量为负数，则返回0。
      *
      * @return 丢失的RTP数据包数量。
      */
     public long getPacketsLost() {
         long lost = getExpectedPackets() - packetsReceived;
         return Math.max(0, lost);
     }

     public double getLossRate() {
         long expected = getExpectedPackets();
         if (expected <= 0) {
             return 0;
         }
         return (double) getPacketsLost() / expected;
     }


     public long getExpectedPackets() {
         if (baseExtendedSeq == -1) {
             return 0;
         }

         return highestExtendedSeq
                 - baseExtendedSeq
                 + 1;
     }

     /**
      * 获取接收到的RTP数据包的最高扩展序列号（取低16位的值）。
      *
      * @return RTP数据包最高扩展序列号的16位整数。
      */
     public int getMaxSeq() {
         return (int) (highestExtendedSeq & 0xFFFF);
     }

     /**
      * 获取RTP包中扩展序列号的循环计数部分。
      *
      * @return 扩展序列号高16位的循环计数部分，表示接收到的序列号已经经历的循环次数。
      */
     public long getCycles() {
         return highestExtendedSeq & 0xFFFF0000L;
     }

     /**
      * 获取扩展序列号的循环计数部分。
      *
      * @return 一个长整数值，表示扩展序列号的循环计数部分，具体为最高扩展序列号的高16位。
      */
     public long getRolloverCount() {
         return highestExtendedSeq >> 16;
     }

     /**
      * 获取当前丢失的RTP数据包数量。
      * <p>
      * 通过计算存储在缺失数据包集合中的项数，确定当前丢失的RTP数据包数量。
      *
      * @return 当前丢失的RTP数据包数量。
      */
     public long getMissingPackets() {
         return missingSet.size();
     }
 }
