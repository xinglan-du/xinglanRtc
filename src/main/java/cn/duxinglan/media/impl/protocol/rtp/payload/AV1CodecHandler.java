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

/** 按 AV1 RTP 第 7.2 节处理编码配置和接收能力。 */
@Slf4j
public final class AV1CodecHandler implements CodecHandler<AV1Parameters> {

    /** AV1 编码配置。 */
    private static final String PROFILE = "profile";
    /** AV1 级别索引。 */
    private static final String LEVEL = "level-idx";
    /** AV1 码率等级。 */
    private static final String TIER = "tier";

    /** @return AV1 参数的运行时类型 */
    @Override
    public Class<AV1Parameters> parameterType() {
        return AV1Parameters.class;
    }

    /**
     * 解析 AV1 格式声明。
     * @param fmtp 可缺省的 SDP 格式属性
     * @return 不可变的编码参数
     * @throws IllegalArgumentException 参数格式或取值无效时抛出
     */
    @Override
    public AV1Parameters parseParameters(@Nullable FmtpAttributes fmtp) {
        // AV1 RTP 第 7.2 节要求分别补齐缺省值，不能因部分字段缺失而覆盖其他声明。
        AV1Parameters defaults = AV1Parameters.DEFAULT;
        int profileCode = FmtpNumbers.read(fmtp, PROFILE, defaults.profile().code);
        int tierCode = FmtpNumbers.read(fmtp, TIER, defaults.tier().code);
        int level = FmtpNumbers.read(fmtp, LEVEL, defaults.levelIndex());
        for (AV1Parameters.Profile profile : AV1Parameters.Profile.values()) {
            if (profile.code == profileCode) {
                for (AV1Parameters.Tier tier : AV1Parameters.Tier.values()) {
                    if (tier.code == tierCode) {
                        return new AV1Parameters(profile, level, tier);
                    }
                }
            }
        }
        log.warn("AV1 配置或码率等级无效，profile={}, tier={}", profileCode, tierCode);
        throw new IllegalArgumentException("AV1 配置或码率等级无效");
    }

    /**
     * 生成独立的 AV1 格式属性。
     * @param parameters 编码参数
     * @return SDP 格式属性
     */
    @Override
    public FmtpAttributes toFmtpAttributes(AV1Parameters parameters) {
        // 保留现有默认 Offer 的字段顺序。
        FmtpAttributes fmtp = new FmtpAttributes();
        fmtp.putParam(LEVEL, Integer.toString(parameters.levelIndex()));
        fmtp.putParam(PROFILE, Integer.toString(parameters.profile().code));
        fmtp.putParam(TIER, Integer.toString(parameters.tier().code));
        return fmtp;
    }

    /**
     * 比较同一轮协商的 AV1 接收能力。
     * @param offer 提议参数
     * @param answer 应答参数
     * @return 协商匹配结果
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(AV1Parameters offer, AV1Parameters answer) {
        // AV1 RTP 第 7.2.3 节允许双方声明不同的接收配置。
        return offer.equals(answer) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }

    /**
     * 判断 AV1 源流能否直接转发。
     * @param source 已确认的源发送配置
     * @param target 订阅端接收能力
     * @return 转发匹配结果
     */
    @Override
    public PayloadMatchResult matchForwarding(AV1Parameters source, AV1Parameters target) {
        // 当前不转码，保守要求 Profile 一致，级别和码率等级不得超过接收上限。
        if (source.profile() != target.profile() || source.levelIndex() > target.levelIndex()
                || source.tier().code > target.tier().code) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        return source.equals(target) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }
}
