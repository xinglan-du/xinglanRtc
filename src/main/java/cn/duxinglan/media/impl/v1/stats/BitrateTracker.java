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


 import lombok.Getter;
 import lombok.ToString;

 import java.util.ArrayDeque;
 import java.util.Deque;

 /**
  * BitrateTracker 用于统计一段时间窗口内的数据传输速率（比特率）。
  * <p>
  * 特性：
  * 1. 使用一个固定大小的滑动窗口存储时间戳和数据字节数的采样信息。
  * 2. 根据滑动窗口中的数据计算当前的比特率。
  * <p>
  * 方法：
  * - {@code onPacket(long nowNs, int bytes)}：用于记录一个新的数据包传输信息。
  * 根据当前时间戳和窗口滑动算法，更新滑动窗口内容，并计算当前比特率。
  * <p>
  * 使用场景：
  * 适用于流媒体、实时通信等需要实时统计数据传输速率的场景。
  */
 @ToString
 @Getter
 public class BitrateTracker {


     private final Deque<Sample> window = new ArrayDeque<>();

     private long bitrateBps;

     public void onPacket(long nowNs, int bytes) {

         window.addLast(new Sample(nowNs, bytes));

         long cutoff = nowNs - 1_000_000_000L;

         while (!window.isEmpty() && window.peekFirst().ts < cutoff) {
             window.pollFirst();
         }

         long sum = 0;
         for (Sample s : window) {
             sum += s.bytes;
         }

         bitrateBps = sum * 8;
     }

     @Override
     public String toString() {
         return "BitrateTracker{" +
                 "window=" + window.size() +
                 ", bitrateBps=" + bitrateBps +
                 '}';
     }

     @ToString
     private static class Sample {
         long ts;
         long bytes;

         Sample(long ts, long bytes) {
             this.ts = ts;
             this.bytes = bytes;
         }
     }
 }
