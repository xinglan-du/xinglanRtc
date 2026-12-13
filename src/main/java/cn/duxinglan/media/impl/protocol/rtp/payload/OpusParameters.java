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
package cn.duxinglan.media.impl.protocol.rtp.payload;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * Opus 的单向接收偏好与发送提示，缺省字段保留为空，避免生成未声明的 SDP 属性。
 * @param minPacketTime 最小封包时长提示，单位毫秒
 * @param inBandFec 是否偏好带内前向纠错
 * @param dtx 是否偏好非连续发送
 * @param constantBitrate 是否偏好恒定码率
 * @param stereo 是否偏好接收立体声
 * @param senderStereo 发送方是否倾向于发送立体声
 * @param maxAverageBitrate 最大接收平均码率，单位 bit/s
 * @param maxPlaybackRate 最大播放采样率，单位 Hz
 * @param maxCaptureRate 发送端最大采集采样率提示，单位 Hz
 */
@Slf4j
public record OpusParameters(@Nullable Integer minPacketTime, @Nullable Boolean inBandFec,
                             @Nullable Boolean dtx, @Nullable Boolean constantBitrate,
                             @Nullable Boolean stereo, @Nullable Boolean senderStereo,
                             @Nullable Integer maxAverageBitrate, @Nullable Integer maxPlaybackRate,
                             @Nullable Integer maxCaptureRate) implements CodecParameters {

    /** 服务端默认 Offer 仅声明 10 毫秒最小封包时间和带内 FEC 偏好。 */
    public static final OpusParameters DEFAULT_OFFER =
            new OpusParameters(10, true, null, null, null, null, null, null, null);

    /**
     * 校验接收能力及发送提示，保留未声明与显式关闭的区别。
     * @param minPacketTime 最小封包时长提示，单位毫秒
     * @param inBandFec 带内前向纠错偏好
     * @param dtx 非连续发送偏好
     * @param constantBitrate 恒定码率偏好
     * @param stereo 接收立体声偏好
     * @param senderStereo 发送立体声提示
     * @param maxAverageBitrate 接收平均码率上限，单位 bit/s
     * @param maxPlaybackRate 播放采样率上限，单位 Hz
     * @param maxCaptureRate 采集采样率上限，单位 Hz
     * @throws IllegalArgumentException 时长、采样率或码率非法时抛出
     */
    public OpusParameters {
        // minptime 是现有浏览器兼容参数，不能超过 RFC 7587 第 4 节的单包时长上限。
        if (minPacketTime != null && (minPacketTime <= 0 || minPacketTime > 120)) {
            log.warn("Opus 最小封包时长无效，minptime={}", minPacketTime);
            throw new IllegalArgumentException("Opus 最小封包时长无效");
        }
        // RFC 7587 第 6.1 节允许此区间内的任意采样率，不影响 RTP 的 48 kHz 时钟。
        if ((maxPlaybackRate != null && (maxPlaybackRate < 8000 || maxPlaybackRate > 48000))
                || (maxCaptureRate != null && (maxCaptureRate < 8000 || maxCaptureRate > 48000))) {
            log.warn("Opus 采样率无效，playback={}, capture={}", maxPlaybackRate, maxCaptureRate);
            throw new IllegalArgumentException("Opus 采样率无效");
        }
        if (maxAverageBitrate != null && maxAverageBitrate <= 0) {
            log.warn("Opus 平均码率上限无效，maxaveragebitrate={}", maxAverageBitrate);
            throw new IllegalArgumentException("Opus 平均码率上限必须为正数");
        }
        // RFC 7587 第 6.1 节建议忽略有效范围外的正数，不钳制为另一项接收能力。
        if (maxAverageBitrate != null && (maxAverageBitrate < 6000 || maxAverageBitrate > 510000)) {
            log.debug("忽略超出建议范围的 Opus 平均码率上限，maxaveragebitrate={}", maxAverageBitrate);
            maxAverageBitrate = null;
        }
    }
}
