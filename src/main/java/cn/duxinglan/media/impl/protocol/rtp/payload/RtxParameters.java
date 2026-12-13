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
 * RFC 4588 第 8 节定义的重传格式。
 * @param associatedPayloadType 同一媒体行的主载荷 PT，无符号 7 位
 * @param rtxTimeMillis 原始包可重传的时间，单位毫秒，未声明时为空
 */
@Slf4j
public record RtxParameters(int associatedPayloadType, @Nullable Integer rtxTimeMillis) implements CodecParameters {

    /**
     * 校验重传关联与时间范围。
     * @param associatedPayloadType 主载荷 PT
     * @param rtxTimeMillis 重传时间，单位毫秒
     * @throws IllegalArgumentException PT 越界或重传时间为负时抛出
     */
    public RtxParameters {
        if (associatedPayloadType < 0 || associatedPayloadType > 127 || (rtxTimeMillis != null && rtxTimeMillis < 0)) {
            log.warn("RTX 参数无效，apt={}, rtx-time={}", associatedPayloadType, rtxTimeMillis);
            throw new IllegalArgumentException("RTX 参数无效");
        }
    }
}
