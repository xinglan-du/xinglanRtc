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

import cn.duxinglan.sdp.entity.type.MediaInfoType;

import java.util.Objects;

/** 统一执行单次协商和跨会话转发的公共格式校验，再按编码分派参数匹配。 */
public final class RtpPayloadMatcher {

    /** 区分同一媒体行的协商与独立会话之间的转发。 */
    private enum Scenario {
        /** 同一轮 Offer 和 Answer。 */
        OFFER_ANSWER,
        /** 从发布端到订阅端。 */
        FORWARDING
    }

    /** 匹配过程无会话状态。 */
    private RtpPayloadMatcher() {
    }

    /**
     * 校验本轮应答是否接受了提议的同一 PT。
     * @param offerType 提议媒体类型
     * @param offer 提议格式
     * @param answerType 应答媒体类型
     * @param answer 应答格式
     * @return 格式匹配结果，方向与媒体行拒绝状态由协商层检查
     * @throws IllegalArgumentException 编码参数类型与处理器不符时抛出
     */
    public static PayloadMatchResult matchOfferAnswer(MediaInfoType offerType, NegotiatedRtpPayload offer,
                                                       MediaInfoType answerType, NegotiatedRtpPayload answer) {
        // 项目的统一 PT 表只允许在两条独立会话之间重映射。
        if (offerType != answerType || offer.payloadType() != answer.payloadType()) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        return match(offerType, offer, answer, Scenario.OFFER_ANSWER);
    }

    /**
     * 比较独立会话的格式，允许外层 PT 不同。
     * @param sourceType 源媒体类型
     * @param source 源发送格式
     * @param targetType 目标媒体类型
     * @param target 目标接收格式
     * @return 编码参数匹配结果，RTX 和 RED 仍需由构建器核实主载荷映射
     * @throws IllegalArgumentException 编码参数类型与处理器不符时抛出
     */
    public static PayloadMatchResult matchForwarding(MediaInfoType sourceType, NegotiatedRtpPayload source,
                                                      MediaInfoType targetType, NegotiatedRtpPayload target) {
        if (sourceType != targetType) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        return match(sourceType, source, target, Scenario.FORWARDING);
    }

    /**
     * 比较解码所需的公共字段，未知编码仍须逐一比较原始名称。
     * @param type 共同媒体类型
     * @param first 提议或发送格式
     * @param second 应答或接收格式
     * @param scenario 匹配场景
     * @return 编码匹配结果
     * @throws IllegalArgumentException 编码参数类型与处理器不符时抛出
     */
    private static PayloadMatchResult match(MediaInfoType type, NegotiatedRtpPayload first,
                                            NegotiatedRtpPayload second, Scenario scenario) {
        if (first.codecType() != second.codecType() || !first.encodingName().equalsIgnoreCase(second.encodingName())
                || first.clockRate() != second.clockRate() || !Objects.equals(first.channels(), second.channels())) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        // RFC 7587 第 7 节要求 Opus 声明为 opus/48000/2，实际立体声由编码内容决定。
        boolean validMedia = switch (first.codecType()) {
            case OPUS -> type == MediaInfoType.AUDIO && first.clockRate() == 48000 && Integer.valueOf(2).equals(first.channels());
            case VP8, VP9, H264, AV1 -> type == MediaInfoType.VIDEO && first.clockRate() == 90000;
            default -> true;
        };
        if (!validMedia) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        // 未登记格式没有专属兼容规则，保留严格匹配，不推测其内部是否引用 PT。
        return CodecHandlerRegistry.find(first.codecType())
                .map(handler -> dispatch(handler, first.codecParameters(), second.codecParameters(), scenario))
                .orElseGet(() -> first.hasSameFormat(second)
                        ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.INCOMPATIBLE);
    }

    /**
     * 捕获注册表处理器的泛型，校验两份参数后调用对应策略。
     * @param <P> 编码参数类型
     * @param handler 编码处理器
     * @param first 提议或发送参数
     * @param second 应答或接收参数
     * @param scenario 匹配场景
     * @return 处理器给出的兼容性结论
     * @throws IllegalArgumentException 编码参数类型与处理器不符时抛出
     */
    private static <P extends CodecParameters> PayloadMatchResult dispatch(
            CodecHandler<P> handler, CodecParameters first, CodecParameters second, Scenario scenario) {
        P left = CodecHandlerRegistry.requireParameters(handler, first);
        P right = CodecHandlerRegistry.requireParameters(handler, second);
        return switch (scenario) {
            case OFFER_ANSWER -> handler.matchOfferAnswer(left, right);
            case FORWARDING -> handler.matchForwarding(left, right);
        };
    }
}
