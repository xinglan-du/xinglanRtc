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

/** 处理 RED 格式声明，主载荷关联由媒体行协商阶段确认。 */
@Slf4j
public final class RedCodecHandler implements CodecHandler<RedParameters> {

    /** @return RED 参数的运行时类型 */
    @Override
    public Class<RedParameters> parameterType() {
        return RedParameters.class;
    }

    /**
     * 解析按冗余层排列的载荷编号。
     * @param fmtp 原始格式属性
     * @return 不可变的 RED 参数
     * @throws IllegalArgumentException 关联参数缺失或无效时抛出
     */
    @Override
    public RedParameters parseParameters(@Nullable FmtpAttributes fmtp) {
        if (fmtp == null || fmtp.getAssociatedPayloadType() != null || !fmtp.getParams().isEmpty()) {
            log.warn("RED 缺少有效的载荷列表");
            throw new IllegalArgumentException("RED 格式参数无效");
        }
        return new RedParameters(fmtp.getRedPayloadTypes());
    }

    /**
     * 生成独立的 RED 格式声明。
     * @param parameters 协议参数
     * @return SDP 格式属性
     */
    @Override
    public FmtpAttributes toFmtpAttributes(RedParameters parameters) {
        // 保留每一层的 PT，包括重复的主编码编号。
        FmtpAttributes fmtp = new FmtpAttributes();
        fmtp.setRedPayloadTypes(parameters.payloadTypes());
        return fmtp;
    }

    /**
     * 检查同一轮协商中的关联编号。
     * @param offer 提议格式
     * @param answer 应答格式
     * @return 统一 PT 表下的参数匹配结果
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(RedParameters offer, RedParameters answer) {
        return offer.equals(answer) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.INCOMPATIBLE;
    }

    /**
     * 比较跨会话的关联格式。
     * @param source 源格式
     * @param target 目标格式
     * @return 不同编号须等待逐层主载荷映射确认
     */
    @Override
    public PayloadMatchResult matchForwarding(RedParameters source, RedParameters target) {
        // 当前不增删冗余层，层数不同时不能仅靠改写 PT 实现兼容。
        if (source.payloadTypes().size() != target.payloadTypes().size()) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        return source.equals(target) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.CONDITIONAL;
    }
}
