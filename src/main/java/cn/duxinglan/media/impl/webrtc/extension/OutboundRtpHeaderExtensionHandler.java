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

import java.util.List;

/** 为一种已协商下行扩展生成元素，不依赖源端的扩展 ID。 */
public interface OutboundRtpHeaderExtensionHandler {

    /** @return 本处理器负责的扩展类型 */
    ExtensionType getType();

    /**
     * 生成订阅端扩展；允许在没有源元素时独立生成 MID 等本地数据。
     * @param extensionId 当前订阅媒体行确认的扩展 ID，范围 1 至 255
     * @param mid 当前订阅媒体行 MID
     * @param extensions 源包内属于本类型的扩展数据，可能为空；不修改输入
     * @return 待编码的下行元素；没有可发送数据时为空列表
     */
    List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions);
}
