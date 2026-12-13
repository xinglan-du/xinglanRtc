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


 import java.util.ArrayDeque;
 import java.util.Deque;
 import java.util.concurrent.TimeUnit;

 /**
  * 在所属媒体执行器内按包更新最近一秒的接收码率。
  * 每个样本只入队和出队各一次，单包更新的摊销时间复杂度为 O(1)。
  */
 public class BitrateTracker {

     /** 一秒统计窗口的长度，单位为纳秒。 */
     private static final long WINDOW_NS = TimeUnit.SECONDS.toNanos(1);

     /** 按到达时间排列的样本，队首为最早的包。 */
     private final Deque<Sample> window = new ArrayDeque<>();

     /** 窗口内所有包的累计字节数。 */
     private long windowBytes;

     /**
      * 更新以当前包到达时刻为终点的一秒滑动窗口。
      * @param nowNs 单调时钟的到达时间，单位为纳秒，按到达顺序传入
      * @param bytes 当前包的字节数
      */
     public void onPacket(long nowNs, int bytes) {
         // 时间差恰好为一秒的样本仍计入窗口，沿用原有边界。
         while (!window.isEmpty() && nowNs - window.getFirst().ts() > WINDOW_NS) {
             windowBytes -= window.removeFirst().bytes();
         }

         // 仅累计新包，避免逐包遍历整个窗口。
         window.addLast(new Sample(nowNs, bytes));
         windowBytes += bytes;
     }

     /**
      * 获取最近一次收包时更新的码率。
      * @return 一秒窗口内的比特数，单位为 bit/s
      */
     public long getBitrateBps() {
         return windowBytes * Byte.SIZE;
     }

     /**
      * 获取当前窗口快照，防止外部修改队列导致累计字节数失准。
      * @return 按到达时间排列的独立样本队列
      */
     public Deque<Sample> getWindow() {
         return new ArrayDeque<>(window);
     }

     /**
      * 输出当前窗口的统计摘要。
      * @return 样本数量和最近一次收包时的码率
      */
     @Override
     public String toString() {
         return "BitrateTracker{" +
                 "window=" + window.size() +
                 ", bitrateBps=" + getBitrateBps() +
                 '}';
     }

     /**
      * 单个入站包的码率样本。
      * @param ts 单调时钟的到达时间，单位为纳秒
      * @param bytes 数据包字节数
      */
     private record Sample(long ts, int bytes) {
     }
 }
