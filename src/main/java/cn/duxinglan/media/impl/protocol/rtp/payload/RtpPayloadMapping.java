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

import org.jspecify.annotations.Nullable;
import java.util.Arrays;
import java.util.Map;

/** 单条订阅关系的不可变 PT 映射，查询不分配对象，也不持有协商模型。 */
public final class RtpPayloadMapping {

    /** 未确认或不兼容，不能将该值写入 RTP 头。 */
    public static final int UNMAPPED = -1;

    /** RFC 3550 第 5.1 节定义的 7 位无符号 PT 值域大小。 */
    static final int CAPACITY = 128;

    /** 首次应答前、停用或拒绝媒体行时使用的空映射。 */
    public static final RtpPayloadMapping EMPTY = new RtpPayloadMapping(Map.of(), Map.of());

    /** 以源 PT 为索引的下行 PT，构造完成后只读。 */
    private final int[] targets = new int[CAPACITY];

    /** 按源 PT 定位 RED 的只读层声明，普通包无需访问协商对象。 */
    private final RedParameters[] redFormats = new RedParameters[CAPACITY];

    /**
     * 将构建阶段已校验的对应关系复制到私有数组。
     * @param sources 已确认的源媒体格式
     * @param mappings 已确认的上下行 PT 对应关系
     */
    RtpPayloadMapping(Map<Integer, Integer> mappings, Map<Integer, NegotiatedRtpPayload> sources) {
        // PT 0 是合法编号，不能使用数组的默认零值表示未匹配。
        Arrays.fill(targets, UNMAPPED);
        mappings.forEach((source, target) -> {
            targets[source] = target;
            if (sources.get(source).codecParameters() instanceof RedParameters red) {
                redFormats[source] = red;
            }
        });
    }

    /**
     * 查询包内需要进一步校验的冗余格式。
     * @param sourcePt 上行 7 位 PT
     * @return RED 的源格式，普通或未确认载荷返回 null
     */
    public @Nullable RedParameters redFormat(int sourcePt) {
        return sourcePt >= 0 && sourcePt < CAPACITY ? redFormats[sourcePt] : null;
    }

    /**
     * 根据源 RTP 头中的载荷编号查询发送编号。
     * @param sourcePayloadType 源 PT，有效范围为 0 至 127
     * @return 下行 PT，越界或未确认时返回 UNMAPPED
     */
    public int targetPayloadType(int sourcePayloadType) {
        if (sourcePayloadType < 0 || sourcePayloadType >= CAPACITY) {
            return UNMAPPED;
        }
        return targets[sourcePayloadType];
    }
}
