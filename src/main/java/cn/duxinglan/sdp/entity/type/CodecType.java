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
package cn.duxinglan.sdp.entity.type;

import cn.duxinglan.sdp.entity.rtp.PayloadRole;
import lombok.extern.slf4j.Slf4j;

/** 统一定义 RTP 编码名称和载荷角色；具体格式参数仍由 SDP fmtp 保存。 */
@Slf4j
public enum CodecType {

    /** VP8 视频编码。 */
    VP8("VP8", PayloadRole.PRIMARY),
    /** VP9 视频编码，各 Profile 共用此编码类型。 */
    VP9("VP9", PayloadRole.PRIMARY),
    /** H.264 视频编码。 */
    H264("H264", PayloadRole.PRIMARY),
    /** AV1 视频编码。 */
    AV1("AV1", PayloadRole.PRIMARY),
    /** Opus 音频编码。 */
    OPUS("opus", PayloadRole.PRIMARY),
    /** RTP 重传格式。 */
    RTX("rtx", PayloadRole.RTX),
    /** RTP 冗余格式。 */
    RED("red", PayloadRole.RED),
    /** ULP 前向纠错格式。 */
    ULPFEC("ulpfec", PayloadRole.FEC),
    /** FlexFEC 格式，兼容原有 flexfec 名称。 */
    FLEXFEC("flexfec", PayloadRole.FEC),
    /** FlexFEC 的 flexfec-03 格式。 */
    FLEXFEC_03("flexfec-03", PayloadRole.FEC),
    /** 未登记编码，保持原有按主媒体载荷分类的兼容行为。 */
    UNKNOWN("", PayloadRole.PRIMARY);

    /** SDP rtpmap 使用的稳定编码名称；UNKNOWN 为空，不用于生成 SDP。 */
    private final String encodingName;

    /** 编码对应的载荷用途。 */
    private final PayloadRole payloadRole;

    /**
     * 定义编码及其载荷用途。
     * @param encodingName SDP 中使用的稳定编码名称
     * @param payloadRole 载荷用途
     */
    CodecType(String encodingName, PayloadRole payloadRole) {
        this.encodingName = encodingName;
        this.payloadRole = payloadRole;
    }

    /**
     * 获取协议编码名称，不依赖枚举项名称。
     * @return SDP 编码名称；UNKNOWN 返回空字符串
     */
    public String getEncodingName() {
        return encodingName;
    }

    /**
     * 获取载荷用途。
     * @return 主媒体、重传、冗余或前向纠错角色
     */
    public PayloadRole getPayloadRole() {
        return payloadRole;
    }

    /**
     * 根据 SDP 编码名称识别编码类型。
     * @param encodingName SDP 编码名称，忽略大小写
     * @return 已登记的编码类型，未匹配时返回 UNKNOWN
     * @throws IllegalArgumentException 编码名称为 null 时抛出
     */
    public static CodecType fromEncodingName(String encodingName) {
        if (encodingName == null) {
            log.warn("无法确定RTP编码类型，编码名称为null");
            throw new IllegalArgumentException("RTP编码名称不能为null");
        }
        // 未登记编码仅标记为 UNKNOWN，调用方仍可通过原始编码名称进行 SDP 协商。
        for (CodecType codecType : values()) {
            if (codecType != UNKNOWN && codecType.encodingName.equalsIgnoreCase(encodingName)) {
                return codecType;
            }
        }
        return UNKNOWN;
    }
}
