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
 package cn.duxinglan.media.util;


 import java.time.Instant;

 public class DateUtils {

     public static Instant ntpToInstant(long ntp64) {
         long seconds = (ntp64 >>> 32) & 0xFFFFFFFFL;
         long fraction = ntp64 & 0xFFFFFFFFL;

         // NTP epoch → Unix epoch 偏移
         long unixSeconds = seconds - 2208988800L;

         // 小数部分换算成纳秒
         long nanos = (fraction * 1_000_000_000L) >>> 32;

         return Instant.ofEpochSecond(unixSeconds, nanos);
     }
 }
