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

import cn.duxinglan.sdp.entity.media.ExtMap;
import cn.duxinglan.sdp.entity.type.MediaDirectionType;

/** 管理一种 RTP 扩展的 SDP 参数，媒体方向和 ID 校验由协商层负责。 */
public interface SdpExtensionHandler extends ExtensionHandler {

    /**
     * 创建本地 Offer 的扩展映射，默认省略附加参数。
     * @param id 当前媒体行使用的扩展 ID
     * @return 本地扩展映射
     */
    default ExtMap createExtMap(int id) {
        return new ExtMap(id, getType().getValue());
    }

    /**
     * 生成 Answer 映射，沿用远端编号，按本地规则输出参数。
     * @param offer 已校验的远端映射
     * @param direction 从本地视角确认的扩展方向
     * @return 本地应答映射
     */
    default ExtMap createAnswer(ExtMap offer, MediaDirectionType direction) {
        return new ExtMap(offer.key(), offer.value(), direction, createExtMap(offer.key()).attributes());
    }

    /**
     * 判断同一 URI 的远端参数是否对应本格式，默认仅接受无参数声明。
     * @param extension 远端扩展映射
     * @return 是否支持该参数组合
     */
    default boolean accepts(ExtMap extension) {
        return extension.attributes().isEmpty();
    }
}
