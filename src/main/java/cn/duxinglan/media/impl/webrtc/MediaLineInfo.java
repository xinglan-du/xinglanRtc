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
package cn.duxinglan.media.impl.webrtc;

import java.nio.charset.StandardCharsets;
import cn.duxinglan.media.impl.context.InboundMediaContext;
import cn.duxinglan.media.impl.context.OutboundMediaContext;
import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;
import cn.duxinglan.media.impl.protocol.rtp.payload.NegotiatedRtpPayload;
import cn.duxinglan.media.module.CacheModel;
import com.fasterxml.jackson.annotation.JsonIgnore;
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.ssrc.SSRC;
import cn.duxinglan.sdp.entity.ssrc.SsrcGroup;
import cn.duxinglan.sdp.entity.ssrc.SsrcGroupType;
import cn.duxinglan.sdp.entity.type.MediaInfoType;
import lombok.Data;
import java.util.*;

/**
 * 表示SDP 媒体行信息的类，封装了媒体类型、标识符及媒体配置信息。
 * 该类用于描述和管理媒体流的相关属性，包括媒体的发送和接收状态。
 */
@Data
public class MediaLineInfo {

    /**
     * 表示媒体信息的类型。
     * 用于区分媒体的具体种类，例如音频或视频。
     * 该变量为 final 类型，一旦初始化后不可更改，确保其在整个生命周期中保持一致性。
     */
    private final MediaInfoType mediaInfoType;

    /**
     * 表示媒体标识符的变量，用于唯一标识SDP 媒体行。
     * 该标识符通常为字符串类型，确保在SDP 媒体行的上下文中具有唯一性。
     * 在多媒体通信系统中，mid 变量用于区分不同的媒体流，支持媒体协商和管理。
     * 该变量为 final 类型，一旦初始化后不可更改。
     */
    private final String mid;

    /**
     * 服务端是否为该媒体行启用下行媒体发送。
     * 与 readOnly 分别控制发送和接收，二者不互相排斥。
     */
    private boolean sendOnly;

    /**
     * 服务端是否允许接收该媒体行的上行媒体数据。
     * 是否具备可发布的媒体参数还需结合 readInfo 和 SSRC 声明判断。
     */
    private boolean readOnly;

    /**
     * 表示发送信息的变量。
     * <p>
     * 该变量用于存储与媒体发送相关的信息，包括 SSRC 和 RTP 负载等。
     * sendInfo 是一个复杂数据结构，提供了对媒体发送所需配置信息的封装。
     * 在多媒体通信的上下文中，该变量负责组织和管理发送端的关键元数据。
     */
    private Info sendInfo;

    /**
     * 表示与媒体接收相关的信息的变量。
     * <p>
     * 该变量用于存储媒体接收端的配置信息和元数据。
     * readInfo 是一个复杂的数据结构，封装了接收端所需的 SSRC、RTP 负载类型以及 SSRC 组等。
     * 在多媒体通信系统中，readInfo 负责管理和组织接收端的关键参数，
     * 确保媒体接收部分的正常运行和有效协作。
     */
    private Info readInfo;


    /** 已确认的下行格式，未协商或被拒绝时为空；仅由所属媒体执行器读写。 */
    private Map<Integer, NegotiatedRtpPayload> acceptedSendPayloads = Map.of();

    /** 独立于上行及本地 Offer 的下行扩展映射，仅由所属媒体执行器读写。 */
    private ExtensionManager acceptedSendExtensions = new ExtensionManager();

    /** 远端已用零端口拒绝此媒体行；此位置保留，但不再用于恢复发送。 */
    private boolean rejected;

    /** 双方在当前媒体行确认的混合扩展格式能力，重新协商时替换。 */
    private boolean extMapAllowMixed;

    /** 当前上行协商的扩展映射，每轮整体替换。 */
    private ExtensionManager extensionManager = new ExtensionManager();

    /** 远端发送方向的扩展映射，与本地下行 Offer 的扩展分开维护。 */
    private ExtensionManager receiveExtensionManager = new ExtensionManager();


    private final WebrtcSdpMediaOutboundContext outboundContext = new WebrtcSdpMediaOutboundContext();

    private final WebrtcSdpMediaInboundContext inboundContext = new WebrtcSdpMediaInboundContext();

    public MediaLineInfo(MediaInfoType mediaInfoType, String mid, boolean sendOnly, boolean readOnly) {
        this.mediaInfoType = mediaInfoType;
        this.mid = mid;
        this.sendOnly = sendOnly;
        this.readOnly = readOnly;
    }


    public void closeSender() {
        this.sendOnly = false;
    }


    public void addExtension(Extension extension) {
        extensionManager.put(extension);
    }

    /** @return 本地发送扩展，或接收轨道已确认的上行扩展 */
    public Collection<Extension> getExtensions() {
        return (sendOnly ? extensionManager : receiveExtensionManager).getExtensionMap().values();
    }


    /**
     * 表示与媒体信息相关的内部封装类。
     * 该类用于管理媒体流的 SSRC、SSRC 组和 RTP 负载等信息。
     */
    @Data
    public static class Info {
        /**
         * ssrcMap 是一个用于存储 SSRC 映射关系的容器。
         * <p>
         * 该映射的键为 SSRC 值，类型为 Long，代表唯一的流标识符。
         * 值为 SSRC 对象，包含与媒体流相关的关键信息，如 cname、streamId 和 trackId。
         * <p>
         * 此映射用于管理和快速查找媒体会话中的 SSRC 信息，
         * 方便对具体的媒体流进行操作和追踪。
         */
        private Map<Long, SSRC> ssrcMap = new HashMap<>();

        /**
         * ssrcGroups 是一个用于存储 SSRC 组的列表。
         * <p>
         * 每个 SSRC 组由一个 {@link SsrcGroup} 对象表示，
         * 其中包含了 SSRC 的分组信息和相关的组类型。
         * <p>
         * 此变量用于描述一些共享或协同关系的 SSRC 集合，
         * 例如协调的媒体流或基于 RTP 的操作组。
         * <p>
         * 在媒体会话中，ssrcGroups 可用于管理特定的
         * SSRC 逻辑分组需求，如硬件编码器需要对多个
         * SSRC 进行联动操作时的场景。
         */
        private List<SsrcGroup> ssrcGroups = new ArrayList<>();

        /**
         * 表示 RTP 负载类型的映射集合。
         * <p>
         * rtpPayloads 的键是整型（Integer），表示 RTP 负载类型编号（payload type）。
         * 值是 {@link RtpPayload} 类型的对象，包含该 RTP 负载类型的详细信息。
         * <p>
         * 通过此映射，可以快速查找和管理会话中的 RTP 负载类型，用于支持媒体处理、传输及协商。
         * <p>
         * 典型应用场景包括：
         * 1. 根据负载类型（payload type）查找对应的媒体编码格式及其参数。
         * 2. 在 RTP 会话中实现负载类型的动态适配和匹配。
         */
        private Map<Integer, RtpPayload> rtpPayloads;

        /** 上行已确认的不可变格式表，按 PT 索引，不经 Jackson 反序列化多态参数。 */
        @JsonIgnore
        private Map<Integer, NegotiatedRtpPayload> negotiatedPayloads = Map.of();

        /**
         * 在源会话执行器生成可跨会话传递的媒体信息。
         * @return 深拷贝可变 SDP 字段并共享不可变协商结果的副本
         * @throws IllegalArgumentException 可变媒体信息无法复制时抛出
         */
        public Info snapshot() {
            // 编码参数由各处理器创建，直接共享只读表，避免重新解析或丢失具体参数类型。
            Info copy = CacheModel.getObjectMapper().convertValue(this, Info.class);
            copy.negotiatedPayloads = negotiatedPayloads;
            return copy;
        }


        /**
         * 判断是否仍为同一组 RTP 流，单纯的格式变化不更换下行 SSRC。
         * @param other 本次协商确认的媒体信息
         * @return SSRC 及分组均未变化时为 true
         */
        public boolean hasSameStreamIdentity(Info other) {
            return ssrcMap.keySet().equals(other.ssrcMap.keySet())
                    && new HashSet<>(ssrcGroups).equals(new HashSet<>(other.ssrcGroups));
        }

        /**
         * 比较已确认格式，忽略不影响转发的反馈能力和描述信息。
         * @param other 当前协商参数
         * @return PT 集合及其格式均未改变时为 true
         */
        public boolean hasSamePayloads(Info other) {
            if (!negotiatedPayloads.keySet().equals(other.negotiatedPayloads.keySet())) {
                return false;
            }
            return negotiatedPayloads.entrySet().stream()
                    .allMatch(entry -> entry.getValue().hasSameFormat(other.negotiatedPayloads.get(entry.getKey())));
        }

        /**
         * 按主媒体流优先的顺序计算当前媒体行的 SSRC，不缓存重新协商前的结果。
         * 此方法为派生计算，不作为 JavaBean 属性参与协商参数的序列化复制。
         * @return 新分配的无符号 32 位 SSRC 数组，FID 主媒体流排在前面；未声明 SSRC 时为空
         */
        public long[] orderedSsrcs() {
            // FID 的第一项为主媒体流，不能依赖 Map 遍历顺序把 RTX 当成主媒体流。
            LinkedHashSet<Long> orderedSsrcs = new LinkedHashSet<>();
            for (SsrcGroup group : ssrcGroups) {
                if (group.getSsrcGroupType() == SsrcGroupType.FID && !group.getSsrcList().isEmpty()) {
                    orderedSsrcs.add(group.getSsrcList().getFirst());
                }
            }
            orderedSsrcs.addAll(ssrcMap.keySet());
            return orderedSsrcs.stream().mapToLong(Long::longValue).toArray();
        }

    }


    /** 向消费者提供已经由远端 Answer 确认的下行协商信息。 */
    public class WebrtcSdpMediaOutboundContext implements OutboundMediaContext.OutboundMediaLineContext {

        /** @return 本地发送 SSRC 和 Offer 载荷信息 */
        @Override
        public Info getSendInfo() {
            return sendInfo;
        }

        /** @return 协商 ID 或 MID 长度是否需要 two-byte 格式 */
        @Override
        public boolean requiresTwoByteExtensions() {
            // MID 按 UTF-8 字节数编码；toffset 固定为三个字节，音频电平固定为一个字节。
            return acceptedSendExtensions.getExtensionMap().keySet().stream().anyMatch(id -> id > 14)
                    || (acceptedSendExtensions.typeToId(ExtensionType.MID).isPresent()
                    && mid.getBytes(StandardCharsets.UTF_8).length > 16);
        }

        /** @return 当前媒体行确认的混合扩展格式能力 */
        @Override
        public boolean isExtMapAllowMixed() {
            return extMapAllowMixed;
        }


        /** @return 下行媒体类型 */
        @Override
        public MediaInfoType getMediaInfoType() {
            return mediaInfoType;
        }

        /** @return 仅包含当前已确认发送格式的有序只读快照 */
        @Override
        public Map<Integer, NegotiatedRtpPayload> getAcceptedSendPayloads() {
            return acceptedSendPayloads;
        }

        /**
         * 查询已确认扩展的类型。
         * @param id 下行扩展 ID
         * @return 对应扩展类型
         */
        @Override
        public Optional<ExtensionType> extensionIdToExtensionType(int id) {
            return acceptedSendExtensions.idToType(id);
        }

        /**
         * 查询已确认扩展的下行 ID。
         * @param type 扩展类型
         * @return 对应下行 ID
         */
        @Override
        public Optional<Integer> extensionTypeToExtensionId(ExtensionType type) {
            return acceptedSendExtensions.typeToId(type);
        }
    }


    /** 按 MID 暴露当前上行参数，不缓存可能随重新协商改变的 SSRC。 */
    public class WebrtcSdpMediaInboundContext implements InboundMediaContext.InboundMediaLineContext {

        /** @return 当前轨道在会话中的 MID */
        @Override
        public String getMid() {
            return mid;
        }

        /** @return 当前协商的全部无符号 32 位 SSRC，主媒体流的 SSRC 排在首位 */
        @Override
        public long[] getAllSsrc() {
            return readInfo.orderedSsrcs();
        }

        /** @return 当前轨道的主媒体流的 SSRC；仅对具有 SSRC 的活动轨道调用 */
        @Override
        public long getMainSsrc() {
            return getAllSsrc()[0];
        }

        @Override
        public MediaInfoType getMediaInfoType() {
            return mediaInfoType;
        }

        @Override
        public Info getInfo() {
            return readInfo;
        }


        @Override
        public Optional<ExtensionType> extensionIdToExtensionType(int id) {
            return receiveExtensionManager.idToType(id);
        }

        @Override
        public Optional<Integer> extensionTypeToExtensionId(ExtensionType type) {
            return receiveExtensionManager.typeToId(type);
        }
    }
}
