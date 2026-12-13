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

import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
import cn.duxinglan.sdp.entity.type.CodecType;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/** 按编码类型共享无状态处理器，统一校验并序列化编码参数。 */
@Slf4j
public final class CodecHandlerRegistry {

    /** 类初始化结束后只读的编码处理器索引。 */
    private static final Map<CodecType, CodecHandler<?>> HANDLERS;

    static {
        // 只登记已实现的策略，避免其他编码误用 VP9 的匹配规则。
        EnumMap<CodecType, CodecHandler<?>> handlers = new EnumMap<>(CodecType.class);
        handlers.put(CodecType.OPUS, new OpusCodecHandler());
        handlers.put(CodecType.RTX, new RtxCodecHandler());
        handlers.put(CodecType.RED, new RedCodecHandler());
        handlers.put(CodecType.AV1, new AV1CodecHandler());
        handlers.put(CodecType.VP8, new VP8CodecHandler());
        handlers.put(CodecType.VP9, new VP9CodecHandler());
        handlers.put(CodecType.H264, new H264CodecHandler());
        HANDLERS = java.util.Collections.unmodifiableMap(handlers);
    }

    /** 禁止创建独立的注册表实例。 */
    private CodecHandlerRegistry() {
    }

    /**
     * 按 SDP 已识别的编码类型查找处理器。
     * @param codecType 编码类型
     * @return 对应处理器，尚未实现时返回空结果
     */
    public static Optional<CodecHandler<?>> find(CodecType codecType) {
        return Optional.ofNullable(HANDLERS.get(codecType));
    }

    /**
     * 按编码类型选择处理器并生成 SDP 格式属性。
     * @param codecType 目标编码类型
     * @param parameters 待序列化的编码参数
     * @return 格式属性，无需输出 fmtp 行时返回 null
     * @throws IllegalArgumentException 编码未注册或参数类型不匹配时抛出
     */
    public static @Nullable FmtpAttributes toFmtpAttributes(CodecType codecType, CodecParameters parameters) {
        // 未注册的编码无法生成可靠的格式属性，不能当作省略 fmtp 处理。
        CodecHandler<?> handler = HANDLERS.get(codecType);
        if (handler == null) {
            log.error("无法序列化 SDP 格式参数，未注册编码处理器，codecType={}", codecType);
            throw new IllegalArgumentException("未注册编码处理器：" + codecType);
        }
        return serialize(handler, parameters);
    }

    /**
     * 捕获处理器的泛型参数，在调用编码策略前校验运行时类型。
     * @param <P> 处理器接受的编码参数类型
     * @param handler 已注册的编码处理器
     * @param parameters 待校验的编码参数
     * @return 格式属性，无需输出 fmtp 行时返回 null
     * @throws IllegalArgumentException 参数类型与处理器不匹配时抛出
     */
    private static <P extends CodecParameters> @Nullable FmtpAttributes serialize(
            CodecHandler<P> handler, CodecParameters parameters) {
        return handler.toFmtpAttributes(requireParameters(handler, parameters));
    }

    /**
     * 统一校验序列化和匹配入口的参数类型。
     * @param <P> 处理器接受的编码参数类型
     * @param handler 已注册的编码处理器
     * @param parameters 待校验的参数
     * @return 类型安全的编码参数
     * @throws IllegalArgumentException 参数类型与处理器不匹配时抛出
     */
    static <P extends CodecParameters> P requireParameters(CodecHandler<P> handler, CodecParameters parameters) {
        // 使用同一类型令牌校验和转换，避免对通配符处理器做未经检查的强制转换。
        Class<P> parameterType = handler.parameterType();
        if (!parameterType.isInstance(parameters)) {
            log.error("编码参数类型不匹配，handler={}, expected={}, actual={}",
                    handler.getClass().getName(), parameterType.getName(),
                    parameters == null ? null : parameters.getClass().getName());
            throw new IllegalArgumentException("编码参数类型不匹配，期望 " + parameterType.getName());
        }
        return parameterType.cast(parameters);
    }
}
