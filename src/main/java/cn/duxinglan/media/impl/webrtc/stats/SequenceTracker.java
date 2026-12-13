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


 import lombok.AccessLevel;
 import lombok.Getter;
 import lombok.ToString;

 import java.util.BitSet;

 /**
  * 在所属媒体执行器内按 SSRC 跟踪 RTP 扩展序列号，使用固定容量的环形位图去重。
  * 位图仅保留可识别的乱序范围，接收和丢包统计覆盖整条流。
  */
 @Getter
 @ToString
 public class SequenceTracker {

     /** RTP 序列号为无符号 16 位，半个序号空间是环形比较的边界。 */
     private static final int HALF_RANGE = 1 << 15;

     /** 覆盖最高序号及之前半个序号空间，包含恰好相差半圈的旧包。 */
     private static final int WINDOW_SIZE = HALF_RANGE + 1;

     /** 最近收到的扩展序号对应的槽位，仅由本实例维护。 */
     @Getter(AccessLevel.NONE)
     @ToString.Exclude
     private final BitSet receivedWindow = new BitSet(WINDOW_SIZE);

     /** 首包的无符号 16 位序号，未收到时为 -1。 */
     private long baseSeq = -1;

     /** 包含回绕次数的最高扩展序号，未收到时为 -1。 */
     private long highestSeq = -1;

     /** 去重后累计收到的包数。 */
     private long received = 0;

     /** 首次收到且落后于最高扩展序号的包数。 */
     private long outOfOrder = 0;

     /**
      * 记录接收到的重复数据包数量。
      *
      * 当收到的序列号已被记录为已接收时，该值用于累计重复出现的次数，
      * 可用于序列跟踪和接收统计分析。
      */
     private long duplicate = 0;

     /**
      * 上一次生成 Receiver Report 时的 expected。
      */
     private long lastExpected;

     /**
      * 上一次生成 Receiver Report 时的 received。
      */
     private long lastReceived;


     /**
      * 按 RFC 3550 附录 A.1 的序列号回绕语义更新接收统计。
      * @param seq16 RTP 序列号，仅使用低 16 位
      */
     public void onPacket(int seq16) {
         long seq = seq16 & 0xFFFFL;
         if (baseSeq < 0) {
             // 首包确定统计起点，初始位图为空。
             baseSeq = seq;
             highestSeq = seq;
             received = 1;
             receivedWindow.set(Math.floorMod(seq, WINDOW_SIZE));
             return;
         }

         long extSeq = extend(seq, highestSeq);
         // 首包靠近零时，上一轮迟到包的扩展序号可能为负。
         int slot = Math.floorMod(extSeq, WINDOW_SIZE);
         if (extSeq > highestSeq) {
             // 前进距离小于一圈。清除新进入窗口的所有槽位，跳过的缺包仍允许稍后补收。
             int previous = Math.floorMod(highestSeq, WINDOW_SIZE);
             if (slot > previous) {
                 receivedWindow.clear(previous + 1, slot + 1);
             } else {
                 receivedWindow.clear(previous + 1, WINDOW_SIZE);
                 receivedWindow.clear(0, slot + 1);
             }
             highestSeq = extSeq;
         } else if (receivedWindow.get(slot)) {
             duplicate++;
             return;
         } else {
             outOfOrder++;
         }

         // 新包和首次补到的乱序包各计一次，重复包不改变 RR 接收计数。
         receivedWindow.set(slot);
         received++;
     }

     /**
      * 将无符号 16 位序号映射到最高序号附近的扩展序号。
      * @param seq 当前无符号 16 位序号
      * @param ref 已接收的最高扩展序号
      * @return 相对参考值的偏移在 [-32768, 32767] 内的扩展序号
      */
     private long extend(long seq, long ref) {
         // 取低 16 位再以有符号差解释，半圈边界保持原有的向后判定。
         int delta = (short) ((seq - ref) & 0xFFFFL);
         return ref + delta;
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
