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
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.type.CodecType;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * 一条媒体行中已确认的不可变 RTP 格式，可跨会话共享。
 * @param payloadType 当前媒体行的 7 位无符号 PT
 * @param codecType 编码类型，载荷角色由该类型提供
 * @param encodingName 原始编码名称，用于区分未登记的编码
 * @param clockRate RTP 时钟频率，单位 Hz
 * @param channels 声道数，未声明时为空
 * @param codecParameters 已解析的编码参数
 */
public record NegotiatedRtpPayload(int payloadType, CodecType codecType, String encodingName,
                                   int clockRate, @Nullable Integer channels, CodecParameters codecParameters) {

    /**
     * 在协商确认时转换一次，脱离可变的 SDP 数据。
     * @param payload 已通过双方格式校验的载荷
     * @return 供媒体执行器共享的格式快照
     * @throws IllegalArgumentException 编码名称或专属参数非法时抛出
     */
    public static NegotiatedRtpPayload from(RtpPayload payload) {
        CodecType type = payload.codecType();
        FmtpAttributes fmtp = payload.getFmtp();
        // 尚无专属处理器的格式保留完整 fmtp 比较语义，包括缺省与空声明的区别。
        CodecParameters parameters = CodecHandlerRegistry.find(type)
                .<CodecParameters>map(handler -> handler.parseParameters(fmtp))
                .orElseGet(() -> new DefaultParameters(fmtp != null, fmtp != null && fmtp.isCompatibleSwitch(),
                        fmtp == null ? null : fmtp.getAssociatedPayloadType(),
                        fmtp == null ? Map.of() : Map.copyOf(fmtp.getParams())));
        return new NegotiatedRtpPayload(payload.getPayloadType(), type, payload.getEncodingName(),
                payload.getClockRate(), payload.getChannels(), parameters);
    }

    /**
     * 按现有统一 PT 策略严格比较，保留编码名大小写兼容性。
     * @param other 订阅端已确认的格式，未确认时为空
     * @return 编号和所有编码参数相同时为 true
     */
    public boolean hasSameFormat(@Nullable NegotiatedRtpPayload other) {
        return other != null && payloadType == other.payloadType && codecType == other.codecType
                && encodingName.equalsIgnoreCase(other.encodingName) && clockRate == other.clockRate
                && java.util.Objects.equals(channels, other.channels) && codecParameters.equals(other.codecParameters);
    }

    /**
     * 尚无专属处理器时保存的原始格式参数快照。
     * @param present 是否存在 fmtp 声明
     * @param compatibleSwitch 原始兼容标记
     * @param associatedPayloadType 关联的主载荷 PT，未声明时为空
     * @param params 不可变的参数键值表
     */
    private record DefaultParameters(boolean present, boolean compatibleSwitch,
                                     @Nullable Integer associatedPayloadType,
                                     Map<String, String> params) implements CodecParameters {
    }
}
