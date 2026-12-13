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

/** 按 RFC 9628 第 6 节解析、序列化和匹配 VP9 配置。 */
public final class VP9CodecHandler implements CodecHandler<VP9Parameters> {

    /** SDP 中标识 VP9 编码配置的参数名。 */
    private static final String PROFILE_ID = "profile-id";

    /** @return VP9 参数的运行时类型 */
    @Override
    public Class<VP9Parameters> parameterType() {
        return VP9Parameters.class;
    }

    /**
     * 提取 VP9 配置，忽略 RFC 9628 第 6 节未定义的参数。
     * @param fmtp SDP 格式参数，允许缺省
     * @return 规范化的 VP9 参数
     * @throws IllegalArgumentException 显式声明的 profile-id 非法时抛出
     */
    @Override
    public VP9Parameters parseParameters(@Nullable FmtpAttributes fmtp) {
        // RFC 9628 第 6.1.1 节要求缺省时推断为 Profile 0。
        if (fmtp == null || !fmtp.getParams().containsKey(PROFILE_ID)) {
            return new VP9Parameters(VP9Parameters.Profile.PROFILE_0, false);
        }
        return new VP9Parameters(VP9Parameters.Profile.fromCode(fmtp.getParams().get(PROFILE_ID)), true);
    }

    /**
     * 按原声明方式生成 VP9 格式参数。
     * @param parameters VP9 编码配置
     * @return 显式配置的格式属性，隐式 Profile 0 返回 null 以省略 fmtp 行
     */
    @Override
    public @Nullable FmtpAttributes toFmtpAttributes(VP9Parameters parameters) {
        // RFC 9628 第 6.1.1 节允许省略 Profile 0，避免生成空的 fmtp 行。
        if (!parameters.profileExplicit()) {
            return null;
        }
        FmtpAttributes fmtp = new FmtpAttributes();
        fmtp.putParam(PROFILE_ID, parameters.profile().code());
        return fmtp;
    }

    /**
     * 校验 RFC 9628 第 6.1.2 节要求的配置对称性。
     * @param offer 提议参数
     * @param answer 应答参数
     * @return VP9 配置匹配结果
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(VP9Parameters offer, VP9Parameters answer) {
        return matchProfile(offer, answer);
    }

    /**
     * 判断发布端编码配置能否直接转发到订阅端。
     * @param source 发布端参数
     * @param target 订阅端参数
     * @return VP9 配置匹配结果
     */
    @Override
    public PayloadMatchResult matchForwarding(VP9Parameters source, VP9Parameters target) {
        return matchProfile(source, target);
    }

    /**
     * 比较有效配置并区分声明方式。
     * @param left 第一份配置
     * @param right 第二份配置
     * @return 有效配置不同则不兼容，仅声明方式不同时仍可匹配
     */
    private PayloadMatchResult matchProfile(VP9Parameters left, VP9Parameters right) {
        if (left.profile() != right.profile()) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        // 显式 Profile 0 与缺省值可互通，但候选排序时优先选择声明相同的格式。
        return left.equals(right) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }
}
