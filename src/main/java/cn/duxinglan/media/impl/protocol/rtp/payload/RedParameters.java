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

import java.util.List;

/**
 * RFC 2198 第 5 节定义的冗余编码格式。
 * @param payloadTypes 按声明顺序保存的 7 位无符号载荷编号，允许重复
 */
@Slf4j
public record RedParameters(List<Integer> payloadTypes) implements CodecParameters {

    /**
     * 固化各层编号，保留同一编码的多个冗余层。
     * @param payloadTypes 非空的载荷编号序列
     * @throws IllegalArgumentException 列表为空或任一 PT 非法时抛出
     */
    public RedParameters {
        if (payloadTypes == null || payloadTypes.isEmpty()
                || payloadTypes.stream().anyMatch(pt -> pt == null || pt < 0 || pt > 127)) {
            log.warn("RED 载荷列表为空或存在非法 PT");
            throw new IllegalArgumentException("RED 载荷列表无效");
        }
        // 每个位置代表一层，不能使用集合去重。
        payloadTypes = List.copyOf(payloadTypes);
    }
}
