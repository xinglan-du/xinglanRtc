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
package cn.duxinglan.media.impl.webrtc.sdp;

import cn.duxinglan.media.impl.protocol.rtp.payload.*;
import cn.duxinglan.media.module.CacheModel;
import cn.duxinglan.sdp.entity.MediaDescription;
import cn.duxinglan.sdp.entity.rtp.PayloadRole;
import cn.duxinglan.sdp.entity.rtp.RtcpFeedback;
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.type.CodecType;
import cn.duxinglan.sdp.entity.type.MediaInfoType;
import lombok.extern.slf4j.Slf4j;

import java.util.*;
import java.util.function.IntFunction;

/** 单轮 SDP 协商的格式选择器，能力表、对端声明和生成的应答互不修改。 */
@Slf4j
final class SdpPayloadNegotiator {

    /** 按原始声明对象缓存本轮解析结果，非法格式用空结果表示，避免重复解析和告警。 */
    private final Map<RtpPayload, Optional<NegotiatedRtpPayload>> parsed = new IdentityHashMap<>();

    /**
     * 解析单个候选格式，不让对端某个非法参数导致整条媒体行丢失。
     * @param raw 原始声明
     * @return 已规范化的格式，参数非法时为空
     */
    private Optional<NegotiatedRtpPayload> parse(RtpPayload raw) {
        return parsed.computeIfAbsent(raw, payload -> {
            // RTP 头只有 7 位可用，WebRTC 复用 RTCP 时还需排除重叠编号（RFC 5761 第 4 节）。
            int pt = payload.getPayloadType();
            if (pt < 0 || pt > 127 || (pt >= 64 && pt <= 95)) {
                log.debug("忽略不可用的 WebRTC PT，pt={}", pt);
                return Optional.empty();
            }
            try {
                return Optional.of(NegotiatedRtpPayload.from(payload));
            } catch (IllegalArgumentException e) {
                log.debug("忽略不支持的 SDP 格式，pt={}", payload.getPayloadType());
                return Optional.empty();
            }
        });
    }

    /**
     * 按本地能力选择远端 Offer 的子集，沿用对端编号并保留本端优先级。
     * @param offer 对端媒体行
     * @param capabilities 本地默认能力
     * @return 关联完整的独立应答声明，按本地优先级排列
     */
    Map<Integer, RtpPayload> answer(MediaDescription offer, Map<Integer, RtpPayload> capabilities) {
        Map<Integer, List<RtpPayload>> byCapability = new LinkedHashMap<>();
        capabilities.keySet().forEach(pt -> byCapability.put(pt, new ArrayList<>()));
        Map<Integer, Integer> primary = new HashMap<>();
        MediaInfoType type = offer.getInfo().type();
        // 先确定各个远端主 PT 对应的本地能力，再按此关系验证 apt 和 RED 每一层。
        for (RtpPayload raw : offer.getRtpPayloads().values()) {
            if (raw.role() == PayloadRole.PRIMARY) {
                select(type, raw, capabilities, primary).ifPresent(local -> {
                    primary.put(raw.getPayloadType(), local.getPayloadType());
                    byCapability.get(local.getPayloadType()).add(response(local, raw));
                });
            }
        }
        for (RtpPayload raw : offer.getRtpPayloads().values()) {
            if (raw.role() == PayloadRole.RTX || raw.role() == PayloadRole.RED) {
                select(type, raw, capabilities, primary).ifPresent(local ->
                        byCapability.get(local.getPayloadType()).add(response(local, raw)));
            }
        }
        // 默认表中的格式维持原有优先级，同一能力的多个候选按远端顺序排列。
        Map<Integer, RtpPayload> ordered = new LinkedHashMap<>();
        byCapability.values().forEach(group -> group.forEach(payload -> ordered.put(payload.getPayloadType(), payload)));
        // response 已缓存每个应答的类型化参数，仅过滤结果，不改动原始提议或能力表。
        IntFunction<NegotiatedRtpPayload> lookup = pt -> {
            RtpPayload payload = ordered.get(pt);
            return payload == null ? null : parse(payload).orElseThrow();
        };
        ordered.values().removeIf(payload -> !hasValidAssociations(parse(payload).orElseThrow(), lookup));
        return ordered;
    }

    /**
     * 匹配本地能力时仅临时对齐 PT，不将本地默认编号写入对端 Offer。
     * @param type 媒体类型
     * @param raw 对端声明
     * @param capabilities 本地默认能力
     * @param primary 对端到本地的主格式关系
     * @return 最优的本地能力，无法直接支持时为空
     */
    private Optional<RtpPayload> select(MediaInfoType type, RtpPayload raw, Map<Integer, RtpPayload> capabilities,
                                        Map<Integer, Integer> primary) {
        // 浏览器可能同时声明未启用的冗余格式，例如没有层列表的视频 RED。
        if (capabilities.values().stream().noneMatch(local -> local.codecType() == raw.codecType())) {
            return Optional.empty();
        }
        Optional<NegotiatedRtpPayload> parsedOffer = parse(raw);
        if (parsedOffer.isEmpty()) {
            return Optional.empty();
        }
        NegotiatedRtpPayload offer = parsedOffer.get();
        RtpPayload best = null;
        for (RtpPayload local : capabilities.values()) {
            if (local.codecType() != offer.codecType()) {
                continue;
            }
            NegotiatedRtpPayload supported = parse(local).orElseThrow();
            CodecParameters parameters = supported.codecParameters();
            if (offer.codecParameters() instanceof RtxParameters rtx && parameters instanceof RtxParameters candidate) {
                if (!PayloadAssociationMatcher.matchesRtx(rtx, candidate, primary)) {
                    continue;
                }
                parameters = rtx;
            } else if (offer.codecParameters() instanceof RedParameters red && parameters instanceof RedParameters candidate) {
                if (!PayloadAssociationMatcher.matchesRed(red, candidate, primary)) {
                    continue;
                }
                parameters = red;
            }
            NegotiatedRtpPayload aligned = new NegotiatedRtpPayload(offer.payloadType(), supported.codecType(),
                    supported.encodingName(), supported.clockRate(), supported.channels(), parameters);
            // 生成同号应答前确认该发送格式在本地能力内，不能仅凭同名或同号接收。
            PayloadMatchResult result = RtpPayloadMatcher.matchForwarding(type, offer, type, aligned);
            if (result == PayloadMatchResult.EXACT_MATCH) {
                return Optional.of(local);
            }
            if (result == PayloadMatchResult.COMPATIBLE && best == null) {
                best = local;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * 复制已匹配的格式并求 RTCP 反馈交集。
     * @param local 本地能力
     * @param remote 已匹配的远端提议
     * @return 保留提议 PT 的 Answer 格式
     */
    private RtpPayload response(RtpPayload local, RtpPayload remote) {
        // Opus 的接收偏好由本端声明，不照抄对方的发送提示；视频沿用已验证的配置。
        RtpPayload template = local.codecType() == CodecType.OPUS ? local : remote;
        RtpPayload result = CacheModel.getObjectMapper().convertValue(template, RtpPayload.class);
        result.setPayloadType(remote.getPayloadType());
        Set<RtcpFeedback> feedback = new LinkedHashSet<>();
        if (local.getRtcpFeedbacks() != null && remote.getRtcpFeedbacks() != null) {
            feedback.addAll(remote.getRtcpFeedbacks());
            feedback.retainAll(local.getRtcpFeedbacks());
        }
        result.setRtcpFeedbacks(feedback.isEmpty() ? null : feedback);
        NegotiatedRtpPayload format = parse(template).orElseThrow();
        parsed.put(result, Optional.of(new NegotiatedRtpPayload(result.getPayloadType(), format.codecType(),
                format.encodingName(), format.clockRate(), format.channels(), format.codecParameters())));
        return result;
    }

    /**
     * 只确认本轮 Offer 已声明且 Answer 中同号兼容的格式。
     * @param offer 提议媒体行
     * @param answer 应答媒体行
     * @return 按应答顺序排列且关联完整的只读格式表
     */
    Map<Integer, NegotiatedRtpPayload> confirm(MediaDescription offer, MediaDescription answer) {
        Map<Integer, NegotiatedRtpPayload> accepted = new LinkedHashMap<>();
        answer.getRtpPayloads().forEach((pt, raw) -> {
            RtpPayload offered = offer.getRtpPayloads().get(pt);
            if (offered == null) {
                return;
            }
            Optional<NegotiatedRtpPayload> proposal = parse(offered);
            Optional<NegotiatedRtpPayload> reply = parse(raw);
            if (proposal.isEmpty() || reply.isEmpty()) {
                return;
            }
            // RFC 3264 第 6 节：同轮协商只确认本次提议的格式，不执行跨会话映射。
            PayloadMatchResult result = RtpPayloadMatcher.matchOfferAnswer(offer.getInfo().type(), proposal.get(),
                    answer.getInfo().type(), reply.get());
            if (result == PayloadMatchResult.EXACT_MATCH || result == PayloadMatchResult.COMPATIBLE) {
                accepted.put(pt, reply.get());
            }
        });
        // Answer 可能删除主载荷。只移除失去关联的格式，检查期间主 PT 索引保持稳定。
        accepted.values().removeIf(format -> !hasValidAssociations(format, accepted::get));
        return Collections.unmodifiableMap(accepted);
    }

    /**
     * 核实同一媒体行中 RTX 和 RED 引用的主载荷均可用。
     * @param format 待检查的类型化格式
     * @param lookup 按 PT 查询本轮候选格式，未找到时返回 null
     * @return 无关联要求或所有主载荷均存在且时钟一致时返回 true
     */
    private static boolean hasValidAssociations(NegotiatedRtpPayload format,
                                                IntFunction<NegotiatedRtpPayload> lookup) {
        // RFC 4588 第 8.1 节和 RFC 2198 第 5 节：关联编号必须在本轮媒体行内解析。
        if (format.codecParameters() instanceof RtxParameters rtx) {
            return hasPrimary(lookup.apply(rtx.associatedPayloadType()), format);
        }
        if (format.codecParameters() instanceof RedParameters red) {
            return red.payloadTypes().stream().allMatch(pt -> hasPrimary(lookup.apply(pt), format));
        }
        return true;
    }

    /**
     * 检查关联目标的角色和时钟。
     * @param primary 被引用的格式，未协商时为空
     * @param associated 发起引用的格式
     * @return 目标为同时钟主载荷时返回 true
     */
    private static boolean hasPrimary(NegotiatedRtpPayload primary, NegotiatedRtpPayload associated) {
        return primary != null && primary.codecType().getPayloadRole() == PayloadRole.PRIMARY
                && primary.clockRate() == associated.clockRate();
    }

    /**
     * 从成功确认的远端提议中读取接收能力。
     * @param remote 远端提议媒体行
     * @param confirmed 同一媒体行已确认且关联完整的 PT 集合
     * @return 按远端声明顺序排列的只读目标格式表
     */
    Map<Integer, NegotiatedRtpPayload> remoteFormats(MediaDescription remote, Set<Integer> confirmed) {
        Map<Integer, NegotiatedRtpPayload> formats = new LinkedHashMap<>();
        // 远端接收偏好（如 Opus 参数）及候选顺序可能与本地 Answer 不同。
        remote.getRtpPayloads().forEach((pt, raw) -> {
            if (confirmed.contains(pt)) {
                formats.put(pt, parse(raw).orElseThrow());
            }
        });
        return Collections.unmodifiableMap(formats);
    }
}
