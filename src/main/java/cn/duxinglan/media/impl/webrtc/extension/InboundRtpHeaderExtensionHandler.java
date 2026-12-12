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

import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;

import java.util.List;

/** 处理一种已协商上行扩展，区分整包拒绝与单个扩展丢弃。 */
public interface InboundRtpHeaderExtensionHandler {

    /** @return 本处理器负责的扩展类型 */
    ExtensionType getType();

    /**
     * 校验并转换同一 RTP 包内属于本类型的全部元素。
     * @param mid 已通过 SDP/SSRC 关联的源媒体行 MID
     * @param elements 本类型的元素，可能为空；不修改列表及元素数据
     * @return 整包是否可接收及可交给媒体路由的扩展数据
     */
    InboundRtpHeaderExtensionResult read(String mid, List<ExtensionElement> elements);
}
