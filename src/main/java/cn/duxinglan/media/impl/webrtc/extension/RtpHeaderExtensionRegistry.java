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

import cn.duxinglan.media.impl.context.InboundMediaContext.InboundMediaLineContext;
import cn.duxinglan.media.impl.context.OutboundMediaContext.OutboundMediaLineContext;
import cn.duxinglan.media.impl.data.ExtensionData;
import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;
import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
import cn.duxinglan.sdp.entity.media.ExtMap;
import cn.duxinglan.sdp.entity.type.MediaDirectionType;
import cn.duxinglan.sdp.entity.type.MediaInfoType;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import cn.duxinglan.media.impl.webrtc.extension.OutboundRtpHeaderExtensionHandler.SendTiming;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 按扩展类型注册独立的入站与出站处理器，并按各自注册顺序执行。
 * 注册表结构不可变；标准处理器无会话状态，可由各媒体执行器共享。
 * 入站与出站操作分别由所属源会话和订阅会话的媒体执行器调用，只处理已解析元数据。
 */
@Slf4j
public class RtpHeaderExtensionRegistry {

    /** 按扩展类型索引的 SDP 处理器。 */
    private final Map<ExtensionType, SdpExtensionHandler> sdpHandlers;

    /** 本地默认扩展及稳定编号，每种类型只配置一次。 */
    private static final List<Extension> OFFER_FORMATS = List.of(
            new Extension(1, ExtensionType.TRANSMISSION_TIME_OFFSET_EXTENSION, MediaInfoType.VIDEO),
            new Extension(2, ExtensionType.MID, null),
            new Extension(3, ExtensionType.AUDIO_LEVEL, MediaInfoType.AUDIO),
            new Extension(4, ExtensionType.VIDEO_ORIENTATION, MediaInfoType.VIDEO),
            new Extension(5, ExtensionType.ABS_SEND_TIME, null));

    /** 标准扩展处理注册表，仅包含服务端已经实现的处理器。 */
    private static final RtpHeaderExtensionRegistry STANDARD = createStandard();

    /** 注册表支持的默认扩展，每个类型仅包含默认参数。 */
    private final List<Extension> defaults;

    /** 按类型索引且保留注册顺序的入站处理器，不允许在运行期间修改。 */
    private final Map<ExtensionType, InboundRtpHeaderExtensionHandler> inboundHandlers;

    /** 按类型索引且保留注册顺序的出站处理器，与入站执行顺序独立。 */
    private final Map<ExtensionType, OutboundRtpHeaderExtensionHandler> outboundHandlers;

    /**
     * 创建独立的方向注册表，列表顺序决定执行顺序，重复注册视为初始化错误。
     * @param inbound 入站处理器列表，排在前面的先校验
     * @param outbound 出站处理器列表，生成的元素按此顺序追加
     * @throws IllegalArgumentException 同一方向重复注册同一扩展类型时抛出
     */
    public RtpHeaderExtensionRegistry(List<InboundRtpHeaderExtensionHandler> inbound,
                                      List<OutboundRtpHeaderExtensionHandler> outbound) {
        this(inbound, outbound, List.of());
    }

    /**
     * 注册各方向处理器并建立默认 Offer 表。
     * @param inbound 入站处理器
     * @param outbound 出站处理器
     * @param sdp SDP 处理器，注册顺序不影响本地编号
     * @throws IllegalArgumentException 同一方向重复注册时抛出
     */
    public RtpHeaderExtensionRegistry(List<InboundRtpHeaderExtensionHandler> inbound,
                                      List<OutboundRtpHeaderExtensionHandler> outbound,
                                      List<SdpExtensionHandler> sdp) {
        sdpHandlers = indexHandlers(sdp);
        inboundHandlers = indexHandlers(inbound);
        outboundHandlers = indexHandlers(outbound);
        defaults = OFFER_FORMATS.stream().filter(extension -> sdpHandlers.containsKey(extension.value())).toList();
    }

    /**
     * 按类型索引处理器，保留各方向的注册顺序。
     * @param <T> 当前方向的处理器类型
     * @param handlers 处理器列表
     * @return 不可变的类型索引
     * @throws IllegalArgumentException 同一类型重复注册时抛出
     */
    private static <T extends ExtensionHandler> Map<ExtensionType, T> indexHandlers(List<T> handlers) {
        Map<ExtensionType, T> index = new LinkedHashMap<>();
        for (T handler : handlers) {
            if (index.putIfAbsent(handler.getType(), handler) != null) {
                log.error("扩展类型重复注册，type:{}", handler.getType());
                throw new IllegalArgumentException("扩展类型重复注册");
            }
        }
        return Collections.unmodifiableMap(index);
    }

    /** @return 包含当前标准扩展实现的共享注册表 */
    public static RtpHeaderExtensionRegistry standard() {
        return STANDARD;
    }

    /** @return 支持 MID、发送时间扩展、音频电平和视频方向的标准注册表 */
    private static RtpHeaderExtensionRegistry createStandard() {
        MidRtpHeaderExtensionHandler midRtpHeaderExtensionHandler = new MidRtpHeaderExtensionHandler();
        TransmissionTimeOffsetExtensionHandler transmissionTimeOffsetExtensionHandler = new TransmissionTimeOffsetExtensionHandler();
        AudioLevelExtensionHandler audioLevelExtensionHandler = new AudioLevelExtensionHandler();
        VideoOrientationExtensionHandler videoOrientationExtensionHandler = new VideoOrientationExtensionHandler();
        AbsoluteSendTimeExtensionHandler absoluteSendTimeExtensionHandler = new AbsoluteSendTimeExtensionHandler();
        // RTP 优先处理 MID，SDP 处理器只声明能力，编号由本地配置决定。
        return new RtpHeaderExtensionRegistry(List.of(midRtpHeaderExtensionHandler, transmissionTimeOffsetExtensionHandler,
                        audioLevelExtensionHandler, videoOrientationExtensionHandler, absoluteSendTimeExtensionHandler),
                List.of(midRtpHeaderExtensionHandler, transmissionTimeOffsetExtensionHandler,
                        audioLevelExtensionHandler, videoOrientationExtensionHandler, absoluteSendTimeExtensionHandler),
                List.of(transmissionTimeOffsetExtensionHandler, midRtpHeaderExtensionHandler,
                        audioLevelExtensionHandler, videoOrientationExtensionHandler, absoluteSendTimeExtensionHandler));
    }

    /** @return 所有媒体行共用的只读默认扩展表 */
    public List<Extension> defaultExtensions() {
        return defaults;
    }

    /**
     * 按内部格式生成 Offer 映射。
     * @param extension 本轮媒体行配置的扩展
     * @return 带有处理器指定属性的映射
     * @throws IllegalArgumentException 配置的格式未注册时抛出
     */
    public ExtMap createExtMap(Extension extension) {
        SdpExtensionHandler handler = sdpHandlers.get(extension.value());
        if (handler == null) {
            log.error("未注册 SDP 扩展，format:{}", extension.value());
            throw new IllegalArgumentException("未注册 SDP 扩展");
        }
        return handler.createExtMap(extension.extensionId());
    }

    /**
     * 按 URI、媒体类型和处理器的参数规则解析远端扩展。
     * @param extension 远端扩展声明
     * @param mediaType 当前媒体类型
     * @return 本地支持的扩展类型
     */
    public Optional<ExtensionType> resolveExtensionType(ExtMap extension, MediaInfoType mediaType) {
        return ExtensionType.forValue(extension.value()).filter(type -> type.supportsMediaType(mediaType))
                .filter(type -> sdpHandlers.containsKey(type) && sdpHandlers.get(type).accepts(extension));
    }

    /**
     * 由匹配远端参数的处理器生成 Answer。
     * @param offer 远端扩展映射
     * @param mediaType 当前媒体类型
     * @param direction 本地允许的扩展方向
     * @return 当前媒体行支持的应答映射，不支持时为空
     */
    public Optional<ExtMap> createAnswer(ExtMap offer, MediaInfoType mediaType, MediaDirectionType direction) {
        return resolveExtensionType(offer, mediaType).map(sdpHandlers::get)
                .map(handler -> handler.createAnswer(offer, direction));
    }

    /**
     * 校验同一编号的扩展 URI 以及处理器支持的参数。
     * @param offer 本地提供的扩展
     * @param answer 远端确认的扩展
     * @return 是否可使用该映射
     */
    public boolean matches(ExtMap offer, ExtMap answer) {
        return offer.value().equals(answer.value()) && ExtensionType.forValue(offer.value())
                .map(sdpHandlers::get).filter(handler -> handler.accepts(answer)).isPresent();
    }

    /**
     * 按当前上行协商映射元素类型，再按注册顺序调用包内存在的类型处理器。
     * @param elements 已解码的入站扩展元素，不修改输入及其数据
     * @param inboundMediaLineContext 当前源媒体行上下文
     * @return 整包接收许可及类型化扩展数据；未协商或未注册的元素不会进入路由
     */
    public InboundRtpHeaderExtensionResult read(List<ExtensionElement> elements,
                                               InboundMediaLineContext inboundMediaLineContext) {
        Map<ExtensionType, List<ExtensionElement>> grouped = new EnumMap<>(ExtensionType.class);
        for (ExtensionElement element : elements) {
            inboundMediaLineContext.extensionIdToExtensionType(element.getId()).ifPresent(type -> {
                if (inboundHandlers.containsKey(type)) {
                    grouped.computeIfAbsent(type, ignored -> new ArrayList<>()).add(element);
                }
            });
        }
        List<ExtensionData> extensions = new ArrayList<>();
        // 遍历注册表，避免让源包元素顺序或枚举声明顺序决定校验顺序。
        for (Map.Entry<ExtensionType, InboundRtpHeaderExtensionHandler> entry : inboundHandlers.entrySet()) {
            List<ExtensionElement> typedElements = grouped.get(entry.getKey());
            if (typedElements == null) {
                continue;
            }
            InboundRtpHeaderExtensionResult result = entry.getValue()
                    .read(inboundMediaLineContext.getMid(), typedElements);
            // MID 等身份扩展可拒绝整包，已收集的其他扩展不能继续投递。
            if (!result.packetAccepted()) {
                return InboundRtpHeaderExtensionResult.rejected();
            }
            extensions.addAll(result.extensions());
        }
        return InboundRtpHeaderExtensionResult.accepted(extensions);
    }

    /**
     * 按出站注册顺序为当前订阅媒体行生成已确认的下行扩展。
     * @param extensions 源媒体路由传递的类型化数据，允许为空；不修改输入
     * @param outboundMediaLineContext 当前下行媒体行上下文
     * @param mid 当前订阅媒体行 MID
     * @return 使用订阅端扩展 ID 的元素列表
     */
    public List<ExtensionElement> write(List<ExtensionData> extensions,
                                        OutboundMediaLineContext outboundMediaLineContext, String mid) {
        return write(extensions, outboundMediaLineContext, mid, null);
    }

    /**
     * 在下行封包前传递本包时钟，按订阅端协商结果生成扩展。
     * @param extensions 源媒体扩展，可为空
     * @param outboundMediaLineContext 订阅媒体行上下文
     * @param mid 订阅媒体行标识
     * @param timing 下行计时信息，缺失时省略依赖源时钟的扩展
     * @return 已映射下行编号的扩展元素
     */
    public List<ExtensionElement> write(List<ExtensionData> extensions,
                                        OutboundMediaLineContext outboundMediaLineContext, String mid,
                                        @Nullable SendTiming timing) {
        Map<ExtensionType, List<ExtensionData>> grouped = new EnumMap<>(ExtensionType.class);
        if (extensions != null) {
            for (ExtensionData extension : extensions) {
                grouped.computeIfAbsent(extension.type(), ignored -> new ArrayList<>()).add(extension);
            }
        }
        List<ExtensionElement> elements = new ArrayList<>();
        for (Map.Entry<ExtensionType, OutboundRtpHeaderExtensionHandler> entry : outboundHandlers.entrySet()) {
            // 按出站注册顺序追加元素；只调用下行已确认的处理器，允许独立生成本地扩展。
            outboundMediaLineContext.extensionTypeToExtensionId(entry.getKey()).ifPresent(id ->
                    elements.addAll(entry.getValue().write(id, mid, grouped.getOrDefault(entry.getKey(), List.of()), timing)));
        }
        return elements;
    }
}
