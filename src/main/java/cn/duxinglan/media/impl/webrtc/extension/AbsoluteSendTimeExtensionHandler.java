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

import java.time.Instant;
import java.util.List;

/** 校验上行 abs-send-time，按订阅端发送时刻独立生成WebRTC 无符号 6.18 定点秒数。 */
@Slf4j
public class AbsoluteSendTimeExtensionHandler implements SdpExtensionHandler, InboundRtpHeaderExtensionHandler, OutboundRtpHeaderExtensionHandler {

    /** WebRTC 无符号 6.18 定点秒数的编码长度，单位为字节。 */
    private static final int ENCODED_LENGTH = 3;

    /** @return abs-send-time 对应的协商类型 */
    @Override
    public ExtensionType getType() {
        return ExtensionType.ABS_SEND_TIME;
    }

    /**
     * 校验上行时间字段，源端计时数据不参与下行封包。
     * @param mid 发布媒体行标识
     * @param elements 本包同类型的扩展元素
     * @return 允许媒体包继续处理，不传递上行时间字段
     */
    @Override
    public InboundRtpHeaderExtensionResult read(String mid, List<ExtensionElement> elements) {
        // 该字段的所有 24 位组合都有定义，仅检查字节数，不以时间数据拒绝媒体包。
        for (ExtensionElement element : elements) {
            if (element.getData().length != ENCODED_LENGTH) {
                log.debug("忽略长度非法的上行 abs-send-time，mid:{}, length:{}", mid, element.getData().length);
            }
        }
        return InboundRtpHeaderExtensionResult.accepted(List.of());
    }

    /**
     * 在下行封包时采样服务器时间。
     * @param extensionId 下行协商编号
     * @param mid 订阅媒体行标识
     * @param extensions 上行时间数据，不使用
     * @return 当前发送时间元素
     */
    @Override
    public List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions) {
        Instant now = Instant.now();
        // WebRTC abs-send-time 取 NTP 秒低 6 位和小数高 18 位。两种纪元相差整倍数的 64 秒。
        long fraction = ((long) now.getNano() << 18) / 1_000_000_000L;
        long value = ((now.getEpochSecond() & 0x3FL) << 18) | fraction;
        // 只写低 24 位，按网络字节序排列。
        byte[] data = {(byte) ((value >>> 16) & 0xFF), (byte) ((value >>> 8) & 0xFF), (byte) (value & 0xFF)};
        return List.of(new ExtensionElement(extensionId, ENCODED_LENGTH, data));
    }
}
