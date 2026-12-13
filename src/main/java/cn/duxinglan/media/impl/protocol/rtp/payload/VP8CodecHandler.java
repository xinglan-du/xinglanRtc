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
import org.jspecify.annotations.Nullable;

/** 按 RFC 7741 第 6 节处理 VP8 解码限制。 */
public final class VP8CodecHandler implements CodecHandler<VP8Parameters> {

    /** 最大接收帧率。 */
    private static final String MAX_FR = "max-fr";
    /** 单帧最大宏块数。 */
    private static final String MAX_FS = "max-fs";

    /** @return VP8 参数的运行时类型 */
    @Override
    public Class<VP8Parameters> parameterType() {
        return VP8Parameters.class;
    }

    /**
     * 解析 VP8 格式声明。
     * @param fmtp 可缺省的 SDP 格式属性
     * @return 不可变的编码参数
     * @throws IllegalArgumentException 参数格式或取值无效时抛出
     */
    @Override
    public VP8Parameters parseParameters(@Nullable FmtpAttributes fmtp) {
        // 保留未声明的限制，避免虚构发布端的实际帧率和尺寸。
        return new VP8Parameters(FmtpNumbers.read(fmtp, MAX_FR, null), FmtpNumbers.read(fmtp, MAX_FS, null));
    }

    /**
     * 生成独立的 VP8 格式属性。
     * @param parameters 编码参数
     * @return SDP 格式属性，没有声明限制时返回 null 省略 fmtp 行
     */
    @Override
    public @Nullable FmtpAttributes toFmtpAttributes(VP8Parameters parameters) {
        if (!parameters.hasLimits()) {
            return null;
        }
        // 仅输出明确声明的上限，保持浏览器原有的缺省行为。
        FmtpAttributes fmtp = new FmtpAttributes();
        if (parameters.maxFrameRate() != null) {
            fmtp.putParam(MAX_FR, parameters.maxFrameRate().toString());
        }
        if (parameters.maxFrameSize() != null) {
            fmtp.putParam(MAX_FS, parameters.maxFrameSize().toString());
        }
        return fmtp;
    }

    /**
     * 比较同一轮协商的 VP8 接收能力。
     * @param offer 提议参数
     * @param answer 应答参数
     * @return 协商匹配结果
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(VP8Parameters offer, VP8Parameters answer) {
        // 双方分别声明接收限制，不能要求两端解码能力相同。
        return offer.equals(answer) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }

    /**
     * 判断 VP8 源流能否直接转发。
     * @param source 发布端声明的接收能力
     * @param target 订阅端接收能力
     * @return 转发匹配结果
     */
    @Override
    public PayloadMatchResult matchForwarding(VP8Parameters source, VP8Parameters target) {
        // 只有实际流的帧率和宏块数才能证明符合目标限制，即使两份 SDP 相同也需确认。
        if (target.hasLimits()) {
            return PayloadMatchResult.CONDITIONAL;
        }
        return source.equals(target) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }
}
