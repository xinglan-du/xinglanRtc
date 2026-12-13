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

import java.util.Map;

/** 按已选定的主 PT 映射核对 SDP 能力和 RTP 转发候选的关联编号。 */
public final class PayloadAssociationMatcher {

    /** 仅提供无状态的编号匹配方法。 */
    private PayloadAssociationMatcher() {
    }

    /**
     * 核对重传格式所关联的主载荷。
     * @param source 源 RTX 参数
     * @param target 目标 RTX 参数
     * @param primary 源主 PT 到目标主 PT 的映射
     * @return 源 apt 映射到目标 apt 时返回 true
     */
    public static boolean matchesRtx(RtxParameters source, RtxParameters target, Map<Integer, Integer> primary) {
        // RFC 4588 第 8.1 节：apt 指向本媒体行的主 PT，跨媒体行比较前须映射。
        Integer mapped = primary.get(source.associatedPayloadType());
        return mapped != null && mapped == target.associatedPayloadType();
    }

    /**
     * 核对冗余格式中每一层的主载荷。
     * @param source 源 RED 参数
     * @param target 目标 RED 参数
     * @param primary 源主 PT 到目标主 PT 的映射
     * @return 层数一致且所有位置的映射均成立时返回 true
     */
    public static boolean matchesRed(RedParameters source, RedParameters target, Map<Integer, Integer> primary) {
        // RFC 2198 第 5 节：逐层核对，不能去重或改变顺序。
        if (source.payloadTypes().size() != target.payloadTypes().size()) {
            return false;
        }
        for (int i = 0; i < source.payloadTypes().size(); i++) {
            Integer mapped = primary.get(source.payloadTypes().get(i));
            if (!target.payloadTypes().get(i).equals(mapped)) {
                return false;
            }
        }
        return true;
    }
}
