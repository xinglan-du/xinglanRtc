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
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按扩展类型注册独立的入站与出站处理器，并按各自注册顺序执行。
 * 注册表结构不可变；标准处理器无会话状态，可由各媒体执行器共享。
 * 入站与出站操作分别由所属源会话和订阅会话的媒体执行器调用，只处理已解析元数据。
 */
@Slf4j
public class RtpHeaderExtensionRegistry {

    /** 标准扩展处理注册表，仅包含服务端已经实现的处理器。 */
    private static final RtpHeaderExtensionRegistry STANDARD = createStandard();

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
        Map<ExtensionType, InboundRtpHeaderExtensionHandler> readers = new LinkedHashMap<>();
        for (InboundRtpHeaderExtensionHandler inboundRtpHeaderExtensionHandler : inbound) {
            if (readers.putIfAbsent(inboundRtpHeaderExtensionHandler.getType(), inboundRtpHeaderExtensionHandler) != null) {
                log.error("入站 RTP 扩展处理器重复注册，type:{}", inboundRtpHeaderExtensionHandler.getType());
                throw new IllegalArgumentException("入站扩展处理器重复注册");
            }
        }
        Map<ExtensionType, OutboundRtpHeaderExtensionHandler> writers = new LinkedHashMap<>();
        for (OutboundRtpHeaderExtensionHandler outboundRtpHeaderExtensionHandler : outbound) {
            if (writers.putIfAbsent(outboundRtpHeaderExtensionHandler.getType(), outboundRtpHeaderExtensionHandler) != null) {
                log.error("出站 RTP 扩展处理器重复注册，type:{}", outboundRtpHeaderExtensionHandler.getType());
                throw new IllegalArgumentException("出站扩展处理器重复注册");
            }
        }
        inboundHandlers = Collections.unmodifiableMap(readers);
        outboundHandlers = Collections.unmodifiableMap(writers);
    }

    /** @return 包含当前标准扩展实现的共享注册表 */
    public static RtpHeaderExtensionRegistry standard() {
        return STANDARD;
    }

    /** @return 入站和出站均按 MID、toffset 顺序注册的标准注册表 */
    private static RtpHeaderExtensionRegistry createStandard() {
        MidRtpHeaderExtensionHandler midRtpHeaderExtensionHandler = new MidRtpHeaderExtensionHandler();
        TransmissionTimeOffsetExtensionHandler transmissionTimeOffsetExtensionHandler = new TransmissionTimeOffsetExtensionHandler();
        // 两个列表分别控制校验和发送顺序；身份扩展优先校验，出站 MID 优先生成。
        return new RtpHeaderExtensionRegistry(List.of(midRtpHeaderExtensionHandler, transmissionTimeOffsetExtensionHandler),
                List.of(midRtpHeaderExtensionHandler, transmissionTimeOffsetExtensionHandler));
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
                    elements.addAll(entry.getValue().write(id, mid, grouped.getOrDefault(entry.getKey(), List.of()))));
        }
        return elements;
    }
}
