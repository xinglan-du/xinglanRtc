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

 @ToString
 @Getter
public class JitterStats {


    private Integer clockRate;

    private double jitter = 0;

    private long firstArrivalNs = -1;
    private long firstRtpTimestamp = -1;
    private long lastTransit = -1;

    public void setClockRate(int clockRate) {
        if (this.clockRate != null && this.clockRate == clockRate) return;
        this.clockRate = clockRate;
        jitter = 0;
        firstArrivalNs = -1;
        firstRtpTimestamp = -1;
        lastTransit = -1;
    }

    public void onRtpPacket(long rtpTimestamp, long arrivalNs) {
        if (clockRate == null) return;
        if (firstArrivalNs < 0) {
            firstArrivalNs = arrivalNs;
            firstRtpTimestamp = rtpTimestamp & 0xFFFFFFFFL;
        }

        long arrivalDeltaNs = arrivalNs - firstArrivalNs;
        long arrivalSeconds = arrivalDeltaNs / 1_000_000_000L;
        long arrivalRemainderNs = arrivalDeltaNs % 1_000_000_000L;
        long arrivalRtp = arrivalSeconds * clockRate
                + (arrivalRemainderNs * clockRate) / 1_000_000_000L;
        long rtpDelta = (rtpTimestamp - firstRtpTimestamp) & 0xFFFFFFFFL;
        long transit = arrivalRtp - rtpDelta;
        if (lastTransit != -1) {
            long d = transit - lastTransit;
            jitter += (Math.abs(d) - jitter) / 16.0;
        }
        lastTransit = transit;
     }


 }
