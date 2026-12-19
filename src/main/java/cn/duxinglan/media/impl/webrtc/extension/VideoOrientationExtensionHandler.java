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

/** 按 URI 协商视频方向，校验长度并原样转发单字节数据。 */
@Slf4j
public final class VideoOrientationExtensionHandler implements SdpExtensionHandler, InboundRtpHeaderExtensionHandler, OutboundRtpHeaderExtensionHandler {

    /** 3GPP TS 26.114 CVO 视频方向的编码长度，单位为字节。 */
    private static final int ENCODED_LENGTH = 1;

    /**
     * 获取协商及路由使用的扩展类型。
     * @return 视频方向扩展类型
     */
    @Override
    public ExtensionType getType() {
        return ExtensionType.VIDEO_ORIENTATION;
    }

    /**
     * 按 URI 接受视频方向声明，忽略附加参数。
     * @param extension 已按 URI 匹配的远端映射
     * @return 始终接受该类型的附加参数
     */
    @Override
    public boolean accepts(ExtMap extension) {
        return true;
    }

    /**
     * 校验 3GPP TS 26.114 CVO 字段长度，非法元素不进入路由，但不拒绝媒体包。
     * @param mid 源媒体行 MID，用于诊断非法扩展
     * @param elements 本包的视频方向元素
     * @return 可转发扩展数据及允许媒体包继续处理的结果
     */
    @Override
    public InboundRtpHeaderExtensionResult read(String mid, List<ExtensionElement> elements) {
        List<ExtensionData> accepted = new ArrayList<>();
        for (ExtensionElement element : elements) {
            if (element.getLength() != ENCODED_LENGTH || element.getData().length != ENCODED_LENGTH) {
                log.debug("丢弃长度非法的入站视频方向，mid:{}, length:{}", mid, element.getData().length);
                continue;
            }
            // 复制协议元数据，不与源报文元素共享可变字节数组。
            accepted.add(new ExtensionData(getType(), ENCODED_LENGTH, element.getData().clone()));
        }
        return InboundRtpHeaderExtensionResult.accepted(accepted);
    }

    /**
     * 用下行 ID 编码有效的视频方向字段。
     * @param extensionId 订阅端确认的扩展 ID
     * @param mid 订阅媒体行 MID，用于诊断非法扩展
     * @param extensions 本包经上行处理的视频方向数据
     * @return 有效的下行元素，不包含长度非法的数据
     */
    @Override
    public List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions) {
        List<ExtensionElement> elements = new ArrayList<>();
        for (ExtensionData extension : extensions) {
            if (extension.length() != ENCODED_LENGTH || extension.data().length != ENCODED_LENGTH) {
                log.debug("丢弃长度非法的出站视频方向，mid:{}, length:{}", mid, extension.data().length);
                continue;
            }
            // 转发时未变换视频画面，保留 CVO 的摄像头朝向、翻转和旋转位。
            elements.add(new ExtensionElement(extensionId, ENCODED_LENGTH, extension.data()));
        }
        return elements;
    }
}
