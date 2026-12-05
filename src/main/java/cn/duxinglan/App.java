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
package cn.duxinglan;

import cn.duxinglan.media.config.AppConfig;
import cn.duxinglan.media.config.WebrtcConfig;
import cn.duxinglan.media.service.MediaServer;
import cn.duxinglan.media.module.CacheModel;
import cn.duxinglan.sdp.entity.Candidate;
import cn.duxinglan.sdp.entity.type.CandidateAddressType;
import cn.duxinglan.sdp.entity.type.CandidateTransportType;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.util.concurrent.GlobalEventExecutor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.InetAddress;

/**
 * 加载启动配置并启动实时媒体服务。
 */
@Slf4j
public class App {

    private static final ChannelGroup allChannels = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);

    /**
     * 加载并校验 YAML，初始化 SDP 所用地址及 ICE candidate，然后启动服务。
     * @param args 空参数时读取当前目录的 xinglan-rtc.yaml，也可传入 --config 和文件路径
     * @throws IllegalArgumentException 启动参数或配置不合法时抛出
     * @throws IOException 配置文件读取或解析失败时抛出
     * @throws InterruptedException 等待服务关闭时被中断
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        if (args.length != 0 && (args.length != 2 || !"--config".equals(args[0]) || args[1].isBlank())) {
            log.error("启动参数错误，用法：java -jar <jar> [--config <yaml>]");
            throw new IllegalArgumentException("启动参数应为空或 --config <yaml>");
        }
        String configPath = args.length == 0 ? "xinglan-rtc.yaml" : args[1];
        WebrtcConfig webrtcConfig = AppConfig.load(configPath).webrtc();

        // 保留 SDP o= 行的本地地址。ICE candidate 单独使用浏览器可达的地址。
        CacheModel.setLocalAddress(InetAddress.ofLiteral("127.0.0.1"));
        Candidate candidate = new Candidate();
        candidate.setFoundation("1");
        candidate.setComponentId(1);
        candidate.setCandidateTransportType(CandidateTransportType.UDP);
        candidate.setConnectionAddress(webrtcConfig.getAdvertisedAddress());
        candidate.setPort(webrtcConfig.getWebrtcRtpPort());
        candidate.setCandidateAddressType(CandidateAddressType.HOST);
        CacheModel.setLocalCandidate(candidate);

        // 配置校验成功后才启动 UDP 和 WebSocket 服务。
        MediaServer mediaServer = MediaServer.getInstance(webrtcConfig);
        mediaServer.startWebrtc();

        allChannels.addAll(mediaServer.getAllChannels());
        allChannels.newCloseFuture().sync();
    }
}
