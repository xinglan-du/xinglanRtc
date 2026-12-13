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
package cn.duxinglan.media.impl.protocol.rtp.payload;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * VP8 接收端声明的解码限制，缺省表示没有提供该项信息。
 * @param maxFrameRate 最大帧率，单位帧每秒
 * @param maxFrameSize 单帧最大宏块数，每个宏块为 16×16 像素
 */
@Slf4j
public record VP8Parameters(@Nullable Integer maxFrameRate, @Nullable Integer maxFrameSize)
        implements CodecParameters {

    /**
     * 校验显式声明的接收上限。
     * @param maxFrameRate 最大帧率，单位帧每秒
     * @param maxFrameSize 单帧最大宏块数
     * @throws IllegalArgumentException 已声明的上限不是正数时抛出
     */
    public VP8Parameters {
        if ((maxFrameRate != null && maxFrameRate <= 0) || (maxFrameSize != null && maxFrameSize <= 0)) {
            log.warn("VP8 解码上限无效，max-fr={}, max-fs={}", maxFrameRate, maxFrameSize);
            throw new IllegalArgumentException("VP8 解码上限必须为正数");
        }
    }

    /** @return 是否至少声明了一项需要核实的解码限制 */
    boolean hasLimits() {
        return maxFrameRate != null || maxFrameSize != null;
    }
}
