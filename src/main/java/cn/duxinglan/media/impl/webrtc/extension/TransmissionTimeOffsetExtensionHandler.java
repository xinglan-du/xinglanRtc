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

import org.jspecify.annotations.Nullable;
import java.util.List;

/** 校验上行 toffset，按订阅端发送时刻独立生成RFC 5450 有符号 24 位 RTP 时钟偏移。 */
@Slf4j
public class TransmissionTimeOffsetExtensionHandler implements SdpExtensionHandler, InboundRtpHeaderExtensionHandler, OutboundRtpHeaderExtensionHandler {

    /** RFC 5450 有符号 24 位 RTP 时钟偏移的编码长度，单位为字节。 */
    private static final int ENCODED_LENGTH = 3;

    /** @return toffset 对应的协商类型 */
    @Override
    public ExtensionType getType() {
        return ExtensionType.TRANSMISSION_TIME_OFFSET_EXTENSION;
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
                log.debug("忽略长度非法的上行 toffset，mid:{}, length:{}", mid, element.getData().length);
            }
        }
        return InboundRtpHeaderExtensionResult.accepted(List.of());
    }

    /**
     * 缺少时钟映射时省略偏移，避免沿用上行值。
     * @param extensionId 下行协商编号
     * @param mid 订阅媒体行标识
     * @param extensions 上行时间数据，不使用
     * @return 空列表
     */
    @Override
    public List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions) {
        return List.of();
    }

    /**
     * 按 RFC 5450 第 2 节计算实际发送时刻相对名义发送时刻的偏移。
     * @param extensionId 下行协商编号
     * @param mid 订阅媒体行标识
     * @param extensions 上行时间数据，不使用
     * @param timing 当前包及最近的源 SR 映射
     * @return 有符号偏移元素，时钟不可用或超出表示范围时为空
     */
    @Override
    public List<ExtensionElement> write(int extensionId, String mid, List<ExtensionData> extensions,
                                        @Nullable SendTiming timing) {
        if (timing == null || timing.report() == null || timing.clockRate() <= 0) {
            return List.of();
        }
        // 源和服务器无需墙钟同步。以 SR 到达时刻近似源 SR 时刻，误差包含上行传输延迟。
        long elapsedNs = System.nanoTime() - timing.report().arrivalNs();
        long elapsedTicks = Math.round(elapsedNs * (double) timing.clockRate() / 1_000_000_000L);
        // RTP 时间戳按 32 位回绕，取相对预计发送时钟的最短有符号差，兼容乱序包。
        long delta = (timing.report().rtpTimestamp() + elapsedTicks - timing.timestamp()) & 0xFFFF_FFFFL;
        long value = delta >= 0x8000_0000L ? delta - 0x1_0000_0000L : delta;
        if (value < -0x80_0000L || value > 0x7F_FFFFL) {
            log.debug("下行 toffset 超出有符号 24 位范围，mid:{}, offset:{}", mid, value);
            return List.of();
        }
        // 只写低 24 位，按网络字节序排列。
        byte[] data = {(byte) ((value >>> 16) & 0xFF), (byte) ((value >>> 8) & 0xFF), (byte) (value & 0xFF)};
        return List.of(new ExtensionElement(extensionId, ENCODED_LENGTH, data));
    }
}
