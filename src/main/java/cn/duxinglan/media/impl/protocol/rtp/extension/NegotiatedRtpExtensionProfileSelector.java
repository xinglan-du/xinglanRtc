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
package cn.duxinglan.media.impl.protocol.rtp.extension;

import cn.duxinglan.media.impl.context.OutboundMediaContext.OutboundMediaLineContext;
import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
import cn.duxinglan.media.impl.protocol.rtp.ExtensionElementType;
import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
import cn.duxinglan.media.impl.protocol.rtp.RtpExtensionUtils;

import java.util.List;
import java.util.Optional;

/**
 * 根据当前下行媒体行的协商结果选择 RTP 扩展编码格式。
 * 每次选择时读取最新协商状态，不缓存可能被后续 Answer 替换的格式许可。
 */
public class NegotiatedRtpExtensionProfileSelector implements RtpExtensionProfileSelector {

    /** 下行媒体行上下文，提供当前确认的 mixed 能力和固定格式要求。 */
    private final OutboundMediaLineContext outboundMediaLineContext;

    /**
     * 创建持有下行媒体行上下文的选择器。
     * @param outboundMediaLineContext 当前下行媒体行上下文
     */
    public NegotiatedRtpExtensionProfileSelector(OutboundMediaLineContext outboundMediaLineContext) {
        this.outboundMediaLineContext = outboundMediaLineContext;
    }

    /**
     * 为待发送的扩展元素选择当前协商允许的编码格式。
     * @param mappedElements 已映射为下行扩展 ID 的元素列表；允许为空，不修改列表或元素
     * @return 扩展块；没有元素时返回空
     */
    @Override
    public Optional<RtpExtension> select(List<ExtensionElement> mappedElements) {
        if (mappedElements == null || mappedElements.isEmpty()) {
            return Optional.empty();
        }
        // RFC 8285 第 6 节：未确认 mixed 时按整条媒体行固定格式，不能随报文内容切换。
        int profile;
        if (outboundMediaLineContext.isExtMapAllowMixed()) {
            profile = RtpExtensionUtils.selectProfile(mappedElements);
        } else if (outboundMediaLineContext.requiresTwoByteExtensions()) {
            profile = ExtensionElementType.TWO_BYTE.getProfile();
        } else {
            profile = ExtensionElementType.ONE_BYTE.getProfile();
        }
        return Optional.of(new RtpExtension(profile, mappedElements));
    }
}
