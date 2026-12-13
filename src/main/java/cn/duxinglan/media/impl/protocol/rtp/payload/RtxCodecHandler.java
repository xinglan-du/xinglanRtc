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

/** 处理 RTX 格式声明，主载荷关联由媒体行协商阶段确认。 */
@Slf4j
public final class RtxCodecHandler implements CodecHandler<RtxParameters> {

    /** RFC 4588 第 8 节定义的重传时长字段。 */
    private static final String RTX_TIME = "rtx-time";

    /** @return RTX 参数的运行时类型 */
    @Override
    public Class<RtxParameters> parameterType() {
        return RtxParameters.class;
    }

    /**
     * 解析主载荷编号及可选的重传时间。
     * @param fmtp 原始格式属性
     * @return 不可变的 RTX 参数
     * @throws IllegalArgumentException 关联参数缺失或无效时抛出
     */
    @Override
    public RtxParameters parseParameters(@Nullable FmtpAttributes fmtp) {
        if (fmtp == null || fmtp.getAssociatedPayloadType() == null || !fmtp.getRedPayloadTypes().isEmpty()) {
            log.warn("RTX 缺少有效的 apt");
            throw new IllegalArgumentException("RTX 格式参数无效");
        }
        return new RtxParameters(fmtp.getAssociatedPayloadType(), FmtpNumbers.read(fmtp, RTX_TIME, null));
    }

    /**
     * 生成独立的 RTX 格式声明。
     * @param parameters 协议参数
     * @return SDP 格式属性
     */
    @Override
    public FmtpAttributes toFmtpAttributes(RtxParameters parameters) {
        // apt 与可选的 rtx-time 属于同一条 fmtp 声明。
        FmtpAttributes fmtp = new FmtpAttributes(parameters.associatedPayloadType());
        if (parameters.rtxTimeMillis() != null) {
            fmtp.putParam(RTX_TIME, parameters.rtxTimeMillis().toString());
        }
        return fmtp;
    }

    /**
     * 检查同一轮协商中的关联编号。
     * @param offer 提议格式
     * @param answer 应答格式
     * @return 统一 PT 表下的参数匹配结果
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(RtxParameters offer, RtxParameters answer) {
        if (offer.associatedPayloadType() != answer.associatedPayloadType()) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        // 重传保留时长不改变主编码身份。
        return offer.equals(answer) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }

    /**
     * 比较跨会话的关联格式。
     * @param source 源格式
     * @param target 目标格式
     * @return 编号不同时需等待主载荷映射
     */
    @Override
    public PayloadMatchResult matchForwarding(RtxParameters source, RtxParameters target) {
        // 两端编号可能不同，必须先核对主载荷映射。
        if (source.associatedPayloadType() != target.associatedPayloadType()) {
            return PayloadMatchResult.CONDITIONAL;
        }
        return matchOfferAnswer(source, target);
    }
}
