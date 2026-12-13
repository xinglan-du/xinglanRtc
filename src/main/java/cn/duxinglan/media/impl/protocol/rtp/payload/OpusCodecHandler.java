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

import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/** 按 RFC 7587 第 6、7 节解析、生成和匹配 Opus 格式参数。 */
@Slf4j
public final class OpusCodecHandler implements CodecHandler<OpusParameters> {

    /** 浏览器最小封包时长提示。 */
    private static final String MIN_PTIME = "minptime";
    /** 带内前向纠错偏好。 */
    private static final String FEC = "useinbandfec";
    /** 非连续发送偏好。 */
    private static final String DTX = "usedtx";
    /** 恒定码率偏好。 */
    private static final String CBR = "cbr";
    /** 接收立体声偏好。 */
    private static final String STEREO = "stereo";
    /** 发送立体声提示。 */
    private static final String SENDER_STEREO = "sprop-stereo";
    /** 接收平均码率上限。 */
    private static final String BITRATE = "maxaveragebitrate";
    /** 播放采样率上限。 */
    private static final String PLAYBACK = "maxplaybackrate";
    /** 采集采样率提示。 */
    private static final String CAPTURE = "sprop-maxcapturerate";

    /** @return Opus 参数的运行时类型 */
    @Override
    public Class<OpusParameters> parameterType() {
        return OpusParameters.class;
    }

    /**
     * 解析已知字段，不将未知参数带入应答。
     * @param fmtp 可缺省的 SDP 格式属性
     * @return Opus 参数快照
     * @throws IllegalArgumentException 参数格式或取值非法时抛出
     */
    @Override
    public OpusParameters parseParameters(@Nullable FmtpAttributes fmtp) {
        // sprop 参数描述发送端，独立于本端接收限制和 rtpmap 中的声道数。
        return new OpusParameters(FmtpNumbers.read(fmtp, MIN_PTIME, null), flag(fmtp, FEC),
                flag(fmtp, DTX), flag(fmtp, CBR), flag(fmtp, STEREO), flag(fmtp, SENDER_STEREO),
                FmtpNumbers.read(fmtp, BITRATE, null), FmtpNumbers.read(fmtp, PLAYBACK, null),
                FmtpNumbers.read(fmtp, CAPTURE, null));
    }

    /**
     * 区分未声明、显式关闭和显式开启。
     * @param fmtp 原始格式参数
     * @param name 协议字段名
     * @return 布尔标记，字段缺省时返回 null
     * @throws IllegalArgumentException 标记不是 0 或 1 时抛出
     */
    private static @Nullable Boolean flag(@Nullable FmtpAttributes fmtp, String name) {
        if (fmtp == null || !fmtp.getParams().containsKey(name)) {
            return null;
        }
        String value = fmtp.getParams().get(name);
        if (!"0".equals(value) && !"1".equals(value)) {
            log.warn("Opus 开关字段无效，参数名={}", name);
            throw new IllegalArgumentException("Opus 开关字段无效：" + name);
        }
        return "1".equals(value);
    }

    /**
     * 序列化显式声明的参数，保留默认 Offer 字段顺序。
     * @param parameters Opus 格式参数
     * @return 独立格式属性，全部缺省时返回 null 以省略 fmtp 行
     */
    @Override
    public @Nullable FmtpAttributes toFmtpAttributes(OpusParameters parameters) {
        FmtpAttributes fmtp = new FmtpAttributes();
        // 保留显式关闭的标记，避免将缺省值写成端点声明。
        if (parameters.minPacketTime() != null) {
            fmtp.putParam(MIN_PTIME, parameters.minPacketTime().toString());
        }
        putFlag(fmtp, FEC, parameters.inBandFec());
        putFlag(fmtp, DTX, parameters.dtx());
        putFlag(fmtp, CBR, parameters.constantBitrate());
        putFlag(fmtp, STEREO, parameters.stereo());
        putFlag(fmtp, SENDER_STEREO, parameters.senderStereo());
        if (parameters.maxAverageBitrate() != null) {
            fmtp.putParam(BITRATE, parameters.maxAverageBitrate().toString());
        }
        if (parameters.maxPlaybackRate() != null) {
            fmtp.putParam(PLAYBACK, parameters.maxPlaybackRate().toString());
        }
        if (parameters.maxCaptureRate() != null) {
            fmtp.putParam(CAPTURE, parameters.maxCaptureRate().toString());
        }
        return fmtp.getParams().isEmpty() ? null : fmtp;
    }

    /**
     * 将显式开关写为 SDP 规定的数字。
     * @param fmtp 输出格式属性
     * @param name 协议字段名
     * @param enabled 开关值，缺省时不输出
     */
    private static void putFlag(FmtpAttributes fmtp, String name, @Nullable Boolean enabled) {
        if (enabled != null) {
            fmtp.putParam(name, enabled ? "1" : "0");
        }
    }

    /**
     * 比较同一轮协商中的单向参数。
     * @param offer 提议参数
     * @param answer 应答参数
     * @return 声明相同时完全匹配，单向偏好不同仍可协商
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(OpusParameters offer, OpusParameters answer) {
        // RFC 7587 第 7 节允许双方分别声明自己的接收偏好及发送提示。
        return offer.equals(answer) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }

    /**
     * 判断直接转发是否还需要核实实际流参数。
     * @param source 发布端参数
     * @param target 订阅端参数
     * @return 需要核实源流时返回待确认，普通偏好差异不阻断匹配
     */
    @Override
    public PayloadMatchResult matchForwarding(OpusParameters source, OpusParameters target) {
        // 发布端的接收码率不能证明发送流满足目标上限，minptime 仅保留为浏览器提示。
        if (target.maxAverageBitrate() != null) {
            return PayloadMatchResult.CONDITIONAL;
        }
        // 发送立体声仅是提示，单声道接收偏好需要结合实际编码确认。
        if (Boolean.TRUE.equals(source.senderStereo()) && !Boolean.TRUE.equals(target.stereo())) {
            return PayloadMatchResult.CONDITIONAL;
        }
        return source.equals(target) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }
}
