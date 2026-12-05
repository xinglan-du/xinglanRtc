package cn.duxinglan.media.config;

import lombok.Data;

/**
 *
 * 版权所有 (c) 2025 www.duxinglan.cn
 * <p>
 * 项目名称：xinglanRtc
 * <p>
 * 本文件属于 xinglanRtc 项目的一部分。
 * <p>
 * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
 * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
 * 收费运维、收费技术支持等行为。
 * <p>
 * 详情请参阅项目根目录下的 LICENSE 文件。
 **/

/**
 * WebRTC 信令监听、UDP 通告与媒体执行器配置。
 */
@Data
public class WebrtcConfig {

    /**
     * 表示是否启用当前配置项的标志。
     * 若为 true，则启用；若为 false，则禁用。
     */
    private boolean enable;

    /**
     * 媒体执行器线程数，正整数；默认使用可用 CPU 核数。
     */
    private int mediaThreadCount = Math.max(1, Runtime.getRuntime().availableProcessors());
    
    /**
     * 信令服务监听的端口号。
     * 用于WebRTC信令传输。
     */
    private int signalingPort = 8080;

    private String signalingPath = "/xinglan";

    /**
     * WebRTC 媒体 UDP 监听端口，也是当前 host candidate 的通告端口。
     */
    private int webrtcRtpPort = 28889;

    /**
     * ICE host candidate 中通告给客户端的 IP 地址，必填。
     */
    private String advertisedAddress;

    /**
     * UDP 发送队列最多容纳的已编码数据报数量。
     */
    private int maxEncodedQueueSize = 1024 * 50;
}
