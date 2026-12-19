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
package cn.duxinglan.media.impl.webrtc.extension;

import cn.duxinglan.media.impl.data.ExtensionData;
import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** 校验入站 MID 的媒体行归属，并为下行重新生成订阅端 MID；实例无会话状态。 */
@Slf4j
public class MidRtpHeaderExtensionHandler implements SdpExtensionHandler, InboundRtpHeaderExtensionHandler, OutboundRtpHeaderExtensionHandler {

    /** @return BUNDLE 媒体行标识类型 */
    @Override
    public ExtensionType getType() {
        return ExtensionType.MID;
    }

    /**
     * 按 RFC 8843 第 15.2 节校验 MID，重复或冲突时拒绝整包；缺失时沿用已知 SSRC。
     * @param mid SDP/SSRC 已确认的源媒体行 MID
     * @param elements 本包协商为 MID 的元素
     * @return 允许接收的 MID 数据，或拒绝整包的结果
     */
    @Override
    public InboundRtpHeaderExtensionResult read(String mid, List<ExtensionElement> elements) {
        if (elements.isEmpty()) {
            return InboundRtpHeaderExtensionResult.accepted(List.of());
        }
        if (elements.size() != 1 || !Arrays.equals(mid.getBytes(StandardCharsets.UTF_8), elements.getFirst().getData())) {
            log.debug("丢弃 MID 重复或归属不符的 RTP 包，mid:{}, count:{}", mid, elements.size());
            return InboundRtpHeaderExtensionResult.rejected();
        }
        byte[] data = elements.getFirst().getData();
        return InboundRtpHeaderExtensionResult.accepted(List.of(new ExtensionData(getType(), data.length, data.clone())));
    }

    /**
     * 使用订阅媒体行生成 MID，源端 MID 及其有无不影响该行为。
     * @param extensionId 订阅端确认的 MID 扩展 ID
     * @param mid 订阅媒体行 MID
     * @param extensions 源端 MID 数据，生成下行 MID 时不使用
     * @return 订阅端 MID 元素
     */
    @Override
    public List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions) {
        // RFC 8843 第 15.2 节：MID 载荷按 UTF-8 编码，不携带零终止符。
        byte[] data = mid.getBytes(StandardCharsets.UTF_8);
        return List.of(new ExtensionElement(extensionId, data.length, data));
    }
}
