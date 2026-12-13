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
     * @return 每个 PT 的独立应答声明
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
                if (!Objects.equals(primary.get(rtx.associatedPayloadType()), candidate.associatedPayloadType())) {
                    continue;
                }
                parameters = rtx;
            } else if (offer.codecParameters() instanceof RedParameters red && parameters instanceof RedParameters candidate) {
                if (!red.payloadTypes().stream().map(primary::get).toList().equals(candidate.payloadTypes())) {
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
     * @return 按应答顺序排列的有效 PT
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
        return accepted;
    }

    /**
     * 从成功确认的远端提议中读取接收能力。
     * @param accepted 已核实主编码关联的远端格式
     * @return 只读的目标格式表
     */
    Map<Integer, NegotiatedRtpPayload> remoteFormats(Map<Integer, RtpPayload> accepted) {
        Map<Integer, NegotiatedRtpPayload> formats = new LinkedHashMap<>();
        // confirm 已验证这些候选并缓存解析结果。
        accepted.forEach((pt, raw) -> formats.put(pt, parse(raw).orElseThrow()));
        return Collections.unmodifiableMap(formats);
    }
}
