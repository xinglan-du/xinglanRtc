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


 public class JitterStats {


     private Integer clockRate;

     private double jitter;

     private long lastTransit;

     private boolean transitInitialized;


     public void setClockRate(int clockRate) {
         if (this.clockRate != null && this.clockRate == clockRate) {
             return;
         }
         jitter = 0;
         lastTransit = 0;
         transitInitialized = false;
         this.clockRate = clockRate;
     }

     public void onRtpPacket(long timestamp) {
         if (clockRate == null) {
             return;
         }
         long arrivalNs = System.nanoTime();
         long arrivalRtpUnits = arrivalNs * clockRate / 1_000_000_000L;
         long transit = arrivalRtpUnits - (timestamp & 0xFFFFFFFFL);

         if (transitInitialized) {
             long d = transit - lastTransit;
             jitter += (Math.abs(d) - jitter) / 16.0;
         } else {
             transitInitialized = true;
         }

         lastTransit = transit;
     }
 }
