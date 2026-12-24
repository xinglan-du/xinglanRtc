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

import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo.SenderClockSnapshot;
import org.jspecify.annotations.Nullable;
import java.util.List;

/** 为一种已协商下行扩展生成元素，不依赖源端的扩展 ID。 */
public interface OutboundRtpHeaderExtensionHandler extends ExtensionHandler {

    /**
     * 生成订阅端扩展；允许在没有源元素时独立生成 MID 等本地数据。
     * @param extensionId 当前订阅媒体行确认的扩展 ID，范围 1 至 255
     * @param mid 当前订阅媒体行 MID
     * @param extensions 源包内属于本类型的扩展数据，可能为空；不修改输入
     * @return 待编码的下行元素；没有可发送数据时为空列表
     */
    List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions);
    /**
     * 当前下行包的计时信息，仅在订阅端媒体执行器内使用。
     * @param timestamp 无符号 32 位 RTP 时间戳
     * @param clockRate 已协商时钟频率，单位 Hz
     * @param report 最近收到的源 SR，尚未收到时为空
     */
    record SendTiming(long timestamp, int clockRate, @Nullable SenderClockSnapshot report) {
    }

    /**
     * 按当前包时钟生成扩展，无需计时的处理器沿用普通写入路径。
     * @param extensionId 下行扩展编号
     * @param mid 下行媒体行标识
     * @param extensions 本类型源数据
     * @param timing 当前包计时信息，旧调用方可省略
     * @return 下行元素列表
     */
    default List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions,
                                         @Nullable SendTiming timing) {
        return write(extensionId, mid, extensions);
    }
}
