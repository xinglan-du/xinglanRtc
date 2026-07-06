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


 import lombok.Getter;
 import lombok.ToString;
 import lombok.extern.slf4j.Slf4j;

 import java.util.HashSet;
 import java.util.Set;

 /**
  * SequenceTracker 类用于跟踪 RTP 序列号的状态，包括计算丢包数量、乱序数量、
  * 期望接收数量以及丢包率等信息。
  * <p>
  * 功能特点：
  * 1. 根据 16 位序列号扩展为完整的 32 位序列号，解决回环问题。
  * 2. 统计收到的总序列号数量、乱序数量以及重复的序列号数量。
  * 3. 提供丢包统计功能，包括计算丢包数量与丢包率。
  * <p>
  * 用途：
  * 适用于需要进行序列号完整性与丢包分析的实时通信场景。
  */
 @Slf4j
 @Getter
 @ToString
 public class SequenceTracker {


     private long baseSeq = -1;
     private long highestSeq = -1;

     private long received = 0;

     private long outOfOrder = 0;
     private long duplicate = 0;
     private final Set<Long> seenSeqs = new HashSet<>();

     /**
      * 上一次生成 Receiver Report 时的 expected。
      */
     private long lastExpected;

     /**
      * 上一次生成 Receiver Report 时的 received。
      */
     private long lastReceived;


     public void onPacket(int seq16) {

         long seq = seq16 & 0xFFFFL;

         if (baseSeq < 0) {
             baseSeq = seq;
             highestSeq = seq;
             received = 1;
             seenSeqs.add(seq);
             return;
         }

         long extSeq = extend(seq, highestSeq);
         if (!seenSeqs.add(extSeq)) {
             duplicate++;
             return;
         }

         if (extSeq > highestSeq) {
             received++;
             highestSeq = extSeq;

         } else {
             outOfOrder++;
             // late packet 依然算作已收到，避免把乱序包误计为丢包
             received++;
         }
     }

     /**
      * 根据给定的当前序列号和参考序列号，扩展生成完整的32位序列号。
      * 通过参考序列号计算当前序列号的实际位置，从而解决16位序列号的回环问题。
      *
      * @param seq 当前收到的16位序列号
      * @param ref 用于参考的32位基准序列号
      * @return 扩展后的完整32位序列号
      */
     private long extend(long seq, long ref) {
         long refLow = ref & 0xFFFFL;
         long diff = seq - refLow;

         if (diff > 32767) diff -= 65536;
         else if (diff < -32768) diff += 65536;

         return ref + diff;
     }

     /**
      * 获取期望收到的序列号数量。
      * 如果 baseSeq 为负值，表示尚未初始化，返回 0。
      * 否则，根据 highestSeq 和 baseSeq 的差值计算期望收到的序列号数量。
      *
      * @return 期望收到的序列号数量，如果未初始化则返回 0
      */
     public long getExpected() {
         if (baseSeq < 0) return 0;
         return highestSeq - baseSeq + 1;
     }

     /**
      * 计算丢失的序列号数量。
      * 如果期望收到的序列号数量大于实际接收到的数量，则认为存在丢失的序列号。
      * 丢失的序列号数量不能为负数，最小值为 0。
      *
      * @return 丢失的序列号数量，至少为 0
      */
     public long getLost() {
         long lost = getExpected() - received;
         return Math.max(0, lost);
     }

     /**
      * 计算丢包率。
      * 丢包率定义为丢失的序列号数量占期望接收的总序列号数量的比例。
      * 在未初始化或期望收到的序列号数量为 0 的情况下，丢包率默认为 0。
      *
      * @return 丢包率的数值。如果未初始化或期望值为 0，则返回 0；否则返回丢包率的计算结果
      */
     public double getLossRate() {
         long expected = getExpected();
         return expected == 0 ? 0 : (double) getLost() / expected;
     }


     /**
      * 生成 Receiver Report 中与序列号相关的统计。
      */
     public SequenceReportSnapshot createReceiverReportSnapshot() {

         long expected = getExpected();
         long received = getReceived();

         long cumulativeLost = getLost();

         long expectedInterval = expected - lastExpected;
         long receivedInterval = received - lastReceived;
         long lostInterval = expectedInterval - receivedInterval;

         int fractionLost = 0;

         if (expectedInterval > 0 && lostInterval > 0) {
             fractionLost = (int) ((lostInterval << 8) / expectedInterval);

             if (fractionLost > 255) {
                 fractionLost = 255;
             }
         }

         lastExpected = expected;
         lastReceived = received;

         return new SequenceReportSnapshot(
                 fractionLost,
                 cumulativeLost,
                 highestSeq
         );
     }


     public record SequenceReportSnapshot(int fractionLost, long cumulativeLost, long extendedMaxSeq) {

     }


 }
