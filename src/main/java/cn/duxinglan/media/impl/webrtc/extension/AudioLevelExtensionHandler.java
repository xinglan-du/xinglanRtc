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
import cn.duxinglan.sdp.entity.media.ExtMap;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/** 按 URI 协商音频电平，校验长度并原样转发单字节数据。 */
@Slf4j
public final class AudioLevelExtensionHandler implements SdpExtensionHandler, InboundRtpHeaderExtensionHandler, OutboundRtpHeaderExtensionHandler {

    /** RFC 6464 第 3 节音频电平的编码长度，单位为字节。 */
    private static final int ENCODED_LENGTH = 1;

    /** @return RFC 6464 音频电平类型 */
    @Override
    public ExtensionType getType() {
        return ExtensionType.AUDIO_LEVEL;
    }

    /**
     * 按 URI 接受音频电平声明，忽略附加参数。
     * @param extension 已按 URI 匹配的远端映射
     * @return 始终接受该类型的附加参数
     */
    @Override
    public boolean accepts(ExtMap extension) {
        return true;
    }

    /**
     * 校验 RFC 6464 第 3 节字段长度，非法元素不进入路由，但不拒绝媒体包。
     * @param mid 源媒体行 MID，用于诊断非法扩展
     * @param elements 本包的音频电平元素
     * @return 可转发扩展数据及允许媒体包继续处理的结果
     */
    @Override
    public InboundRtpHeaderExtensionResult read(String mid, List<ExtensionElement> elements) {
        List<ExtensionData> accepted = new ArrayList<>();
        for (ExtensionElement element : elements) {
            if (element.getLength() != ENCODED_LENGTH || element.getData().length != ENCODED_LENGTH) {
                log.debug("丢弃长度非法的入站音频电平，mid:{}, length:{}", mid, element.getData().length);
                continue;
            }
            // 复制协议元数据，不与源报文元素共享可变字节数组。
            accepted.add(new ExtensionData(getType(), ENCODED_LENGTH, element.getData().clone()));
        }
        return InboundRtpHeaderExtensionResult.accepted(accepted);
    }

    /**
     * 用下行 ID 编码有效电平字段，保持既有字节转发行为。
     * @param extensionId 订阅端确认的扩展 ID
     * @param mid 订阅媒体行 MID，用于诊断非法扩展
     * @param extensions 本包经上行处理的音频电平数据
     * @return 有效的下行元素，不包含长度非法的数据
     */
    @Override
    public List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions) {
        List<ExtensionElement> elements = new ArrayList<>();
        for (ExtensionData extension : extensions) {
            if (extension.length() != ENCODED_LENGTH || extension.data().length != ENCODED_LENGTH) {
                log.debug("丢弃长度非法的出站音频电平，mid:{}, length:{}", mid, extension.data().length);
                continue;
            }
            // 仅替换订阅端 ID，不解释或修改扩展字节。
            elements.add(new ExtensionElement(extensionId, ENCODED_LENGTH, extension.data()));
        }
        return elements;
    }
}
