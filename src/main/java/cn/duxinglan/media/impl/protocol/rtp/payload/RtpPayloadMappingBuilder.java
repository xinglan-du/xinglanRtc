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

import cn.duxinglan.sdp.entity.rtp.PayloadRole;
import cn.duxinglan.sdp.entity.type.MediaInfoType;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;

/** 根据两条媒体行已确认的格式构建单向 PT 映射，所有候选筛选均在协商阶段完成。 */
@Slf4j
public final class RtpPayloadMappingBuilder {

    /** 不在不同订阅关系之间共享构建状态。 */
    private RtpPayloadMappingBuilder() {
    }

    /**
     * 先确定主载荷，再按主载荷的对应关系验证 RTX 和 RED。
     * @param sourceType 发布媒体类型
     * @param sources 按上行 PT 索引的已确认发送格式
     * @param targetType 订阅媒体类型
     * @param targets 按下行 PT 索引并按协商优先级迭代的已确认接收格式
     * @return 可整体替换的映射快照，不同媒体类型或无可用格式时返回空映射
     * @throws IllegalArgumentException PT 索引无效或编码参数类型不匹配时抛出
     */
    public static RtpPayloadMapping build(MediaInfoType sourceType, Map<Integer, NegotiatedRtpPayload> sources,
                                          MediaInfoType targetType, Map<Integer, NegotiatedRtpPayload> targets) {
        if (sourceType != targetType || sources.isEmpty() || targets.isEmpty()) {
            return RtpPayloadMapping.EMPTY;
        }
        validate(sources);
        validate(targets);
        // 单独保存主载荷结果，避免依赖声明顺序或将修复载荷当作主编码。
        Map<Integer, Integer> primary = new HashMap<>();
        for (NegotiatedRtpPayload source : sources.values()) {
            if (source.codecType().getPayloadRole() == PayloadRole.PRIMARY) {
                select(sourceType, source, targets, Map.of(), primary);
            }
        }
        if (primary.isEmpty()) {
            return RtpPayloadMapping.EMPTY;
        }
        Map<Integer, Integer> mappings = new HashMap<>(primary);
        for (NegotiatedRtpPayload source : sources.values()) {
            PayloadRole role = source.codecType().getPayloadRole();
            // FEC 需要额外的保护流关系，尚未支持时不建立转发映射。
            if (role == PayloadRole.RTX || role == PayloadRole.RED) {
                select(sourceType, source, targets, primary, mappings);
            }
        }
        return new RtpPayloadMapping(mappings, sources);
    }

    /**
     * 防止键值不一致导致错误查表或越界写入。
     * @param formats 媒体行协商格式
     * @throws IllegalArgumentException 载荷编号越界或与索引不符时抛出
     */
    private static void validate(Map<Integer, NegotiatedRtpPayload> formats) {
        formats.forEach((pt, format) -> {
            if (pt == null || pt < 0 || pt >= RtpPayloadMapping.CAPACITY || format == null || pt != format.payloadType()) {
                log.error("媒体行 PT 索引无效，索引={}, 格式 PT={}", pt, format == null ? null : format.payloadType());
                throw new IllegalArgumentException("媒体行 PT 索引无效");
            }
        });
    }

    /**
     * 优先完全匹配，其次优先沿用源 PT，同级候选保留下行声明顺序。
     * @param type 双方媒体类型
     * @param source 源格式
     * @param targets 有序下行格式
     * @param primary 已确认的主载荷映射
     * @param mappings 本轮构建结果
     * @throws IllegalArgumentException 编码参数类型与处理器不匹配时抛出
     */
    private static void select(MediaInfoType type, NegotiatedRtpPayload source,
                               Map<Integer, NegotiatedRtpPayload> targets, Map<Integer, Integer> primary,
                               Map<Integer, Integer> mappings) {
        int selected = RtpPayloadMapping.UNMAPPED;
        PayloadMatchResult best = PayloadMatchResult.INCOMPATIBLE;
        for (NegotiatedRtpPayload target : targets.values()) {
            if (source.codecType() != target.codecType()) {
                continue;
            }
            PayloadMatchResult result = RtpPayloadMatcher.matchForwarding(type, source, type, target);
            if (result == PayloadMatchResult.INCOMPATIBLE) {
                continue;
            }
            // 同号 RTX 也可能绑定不同主编码，任何 RTX 候选都必须验证 apt。
            if (source.codecParameters() instanceof RtxParameters rtx
                    && target.codecParameters() instanceof RtxParameters remote) {
                int mapped = primary.getOrDefault(rtx.associatedPayloadType(), RtpPayloadMapping.UNMAPPED);
                if (mapped != remote.associatedPayloadType()
                        || targets.get(mapped).clockRate() != target.clockRate()) {
                    continue;
                }
                // 两端 apt 编号不同导致的待确认状态已由主载荷映射消解。
                if (result == PayloadMatchResult.CONDITIONAL && rtx.associatedPayloadType() != mapped) {
                    result = PayloadMatchResult.COMPATIBLE;
                }
            }
            // RFC 2198 第 5 节：第一项是主编码，其余层也要按声明顺序逐项匹配。
            if (source.codecParameters() instanceof RedParameters red
                    && target.codecParameters() instanceof RedParameters remote) {
                if (!matchesRed(red, remote, primary, targets, target.clockRate())) {
                    continue;
                }
                result = red.equals(remote) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
            }
            if (result != PayloadMatchResult.EXACT_MATCH && result != PayloadMatchResult.COMPATIBLE) {
                continue;
            }
            boolean samePt = target.payloadType() == source.payloadType();
            boolean betterFormat = result == PayloadMatchResult.EXACT_MATCH && best == PayloadMatchResult.COMPATIBLE;
            if (selected == RtpPayloadMapping.UNMAPPED || betterFormat || (result == best && samePt)) {
                selected = target.payloadType();
                best = result;
            }
        }
        if (selected != RtpPayloadMapping.UNMAPPED) {
            mappings.put(source.payloadType(), selected);
        }
    }

    /**
     * 核实每层编码都已映射到目标声明中的对应位置。
     * @param source 上行 RED 参数
     * @param target 下行 RED 参数
     * @param primary 已确认的主编码映射
     * @param targets 下行协商格式
     * @param clockRate RED 时钟频率，单位 Hz
     * @return 所有层都可直接转发时为 true
     */
    private static boolean matchesRed(RedParameters source, RedParameters target, Map<Integer, Integer> primary,
                                      Map<Integer, NegotiatedRtpPayload> targets, int clockRate) {
        // 处理器已确认层数相同，不能用集合比较而丢失重复层。
        for (int i = 0; i < source.payloadTypes().size(); i++) {
            Integer mapped = primary.get(source.payloadTypes().get(i));
            if (mapped == null || !mapped.equals(target.payloadTypes().get(i))
                    || targets.get(mapped).clockRate() != clockRate) {
                return false;
            }
        }
        return true;
    }
}
