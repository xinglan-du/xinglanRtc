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

import java.util.List;

/**
 * 上行扩展处理结果，拒绝报文时调用方必须在更新媒体统计前停止处理。
 * @param packetAccepted 是否允许继续处理当前 RTP 包
 * @param extensions 本包可交给媒体路由的扩展数据；列表结构不可变
 */
public record InboundRtpHeaderExtensionResult(boolean packetAccepted, List<ExtensionData> extensions) {

    /**
     * 复制结果列表，避免处理器后续修改列表影响路由投递。
     * @param packetAccepted 是否允许继续处理 RTP 包
     * @param extensions 可交给路由的扩展数据
     */
    public InboundRtpHeaderExtensionResult {
        extensions = List.copyOf(extensions);
    }

    /**
     * 创建允许报文继续处理的结果。
     * @param extensions 已通过本类型校验的扩展数据
     * @return 接收结果
     */
    public static InboundRtpHeaderExtensionResult accepted(List<ExtensionData> extensions) {
        return new InboundRtpHeaderExtensionResult(true, extensions);
    }

    /** @return 拒绝整个 RTP 包且不包含扩展数据的结果 */
    public static InboundRtpHeaderExtensionResult rejected() {
        return new InboundRtpHeaderExtensionResult(false, List.of());
    }
}
