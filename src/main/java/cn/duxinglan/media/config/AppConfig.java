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
package cn.duxinglan.media.config;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * 按协议分组的启动配置。
 * @param webrtc WebRTC 服务配置
 */
@Slf4j
public record AppConfig(WebrtcConfig webrtc) {

    /** 配置专用解析器，对未知字段、重复字段和字段类型错误立即报错。 */
    private static final YAMLMapper YAML_MAPPER = YAMLMapper.builder()
            .configureForJackson2()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    /**
     * 从指定文件加载一个 YAML 文档，在任何网络服务启动前完成校验。
     * @param fileName 配置文件路径
     * @return 校验通过的应用配置
     * @throws IllegalArgumentException 文件路径或配置值不合法
     * @throws IOException 文件读取或 YAML 解析失败
     */
    public static AppConfig load(String fileName) throws IOException {
        Path path;
        try {
            path = Path.of(fileName).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            log.error("启动配置文件路径无效", e);
            throw e;
        }

        // Jackson 3 将读取和解析错误包装为运行时异常，这里保留调用方的 IOException 契约。
        AppConfig config;
        try {
            config = YAML_MAPPER.readValue(path.toFile(), AppConfig.class);
        } catch (JacksonException e) {
            log.error("读取启动配置失败，文件为 {}", path, e);
            throw new IOException("读取启动配置失败，文件为 " + path, e);
        }

        require(config != null && config.webrtc() != null, path, "必须指定 webrtc 配置段");
        WebrtcConfig webrtc = config.webrtc();
        require(webrtc.getSignalingPort() >= 1 && webrtc.getSignalingPort() <= 65535,
                path, "webrtc.signalingPort 必须在 1 至 65535 之间");
        require(webrtc.getWebrtcRtpPort() >= 1 && webrtc.getWebrtcRtpPort() <= 65535,
                path, "webrtc.webrtcRtpPort 必须在 1 至 65535 之间");
        require(webrtc.getSignalingPath() != null && webrtc.getSignalingPath().startsWith("/"),
                path, "webrtc.signalingPath 必须以 / 开头");
        require(webrtc.getMediaThreadCount() > 0, path, "webrtc.mediaThreadCount 必须为正整数");
        require(webrtc.getMaxEncodedQueueSize() > 0, path, "webrtc.maxEncodedQueueSize 必须为正整数");

        // host candidate 需要单播 IP 字面量，校验过程不查询 DNS。
        String address = webrtc.getAdvertisedAddress();
        require(address != null && !address.isBlank() && !address.contains("%") && !address.startsWith("["),
                path, "webrtc.advertisedAddress 必须为 IPv4 或 IPv6 地址");
        InetAddress advertisedAddress;
        try {
            advertisedAddress = InetAddress.ofLiteral(address);
        } catch (IllegalArgumentException e) {
            log.error("启动配置无效，文件为 {}，webrtc.advertisedAddress 必须为 IPv4 或 IPv6 地址", path, e);
            throw new IllegalArgumentException("webrtc.advertisedAddress 必须为 IPv4 或 IPv6 地址", e);
        }
        require(!advertisedAddress.isAnyLocalAddress() && !advertisedAddress.isMulticastAddress(),
                path, "webrtc.advertisedAddress 不能使用通配地址或组播地址");
        return config;
    }

    /**
     * 记录字段校验失败的原因并中止启动。
     * @param valid 字段是否有效
     * @param path 配置文件路径
     * @param message 包含配置字段名称的校验信息
     * @throws IllegalArgumentException 校验失败时抛出
     */
    private static void require(boolean valid, Path path, String message) {
        if (!valid) {
            log.error("启动配置无效，文件为 {}，原因是 {}", path, message);
            throw new IllegalArgumentException(message);
        }
    }
}
