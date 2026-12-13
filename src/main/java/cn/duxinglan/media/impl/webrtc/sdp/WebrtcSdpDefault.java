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

import cn.duxinglan.media.impl.webrtc.sdp.payload.VideoPayload;
import cn.duxinglan.media.impl.protocol.rtp.payload.AV1Parameters;
import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters;
import cn.duxinglan.media.impl.protocol.rtp.payload.VP8Parameters;
import cn.duxinglan.media.impl.protocol.rtp.payload.CodecHandlerRegistry;
import cn.duxinglan.media.impl.protocol.rtp.payload.OpusParameters;
import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.PacketizationMode;
import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.Profile;
import cn.duxinglan.media.impl.protocol.rtp.payload.VP9Parameters;
import cn.duxinglan.sdp.entity.type.CodecType;
import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
import cn.duxinglan.sdp.entity.media.*;
import cn.duxinglan.media.impl.protocol.rtp.payload.RedParameters;
import cn.duxinglan.sdp.entity.rtp.RtcpFeedback;
import cn.duxinglan.sdp.entity.rtp.RtcpFeedbackType;
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.session.*;
import cn.duxinglan.sdp.entity.type.*;
import org.apache.commons.lang3.StringUtils;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * WebrtcSdpDefault 是一个工具类，提供了在 WebRTC 会话描述协议 (SDP) 上的默认值设置和工厂方法。
 * 这些方法广泛应用于构建 WebRTC SDP 数据结构以及生成默认配置。
 */
public class WebrtcSdpDefault {

    /** 默认 Opus 主载荷的 7 位无符号 PT，供 RED 关联复用。 */
    private static final int OPUS_PT = 111;

    public static Info defaultInfo(MediaInfoType mediaInfoType) {
        return new Info(mediaInfoType, 9, MediaTransportType.UDP_TLS_RTP_SAVPF);
    }

    public static Connection defaultConnection() {
        return new Connection(NetworkType.IN, IpVerType.IPV4, "0.0.0.0");
    }

    public static RtcpConnection defaultRtcpConnection() {
        return new RtcpConnection(9, NetworkType.IN, IpVerType.IPV4, "0.0.0.0");
    }


    public static Fingerprint defaultFingerprint(String finger) {
        return new Fingerprint(SecurityType.SHA256, finger);
    }

    public static Setup defaultSetup() {
        return new Setup(SetupType.PASSIVE);
    }

    public static MId defaultMid(String mid) {
        return new MId(mid);
    }

    public static MediaDirection defaultMediaDirection(MediaLineInfo value) {
        if (value.isSendOnly()) {
            return new MediaDirection(MediaDirectionType.SENDONLY);
        } else if (value.isReadOnly()) {
            return new MediaDirection(MediaDirectionType.RECVONLY);
        } else {
            return new MediaDirection(MediaDirectionType.INACTIVE);
        }
    }

    public static RtcpMux defaultRtcpMux() {
        return new RtcpMux(true);
    }


    public static MSId defaultMsid(String streamId) {
        return new MSId(streamId, null);
    }

    public static MediaLineInfo createNullVideoMediaLineInfo(String mid) {
        return new MediaLineInfo(MediaInfoType.VIDEO, mid, true, false);
    }

    public static MediaLineInfo createNullAudioMediaLineInfo(String mid) {
        return new MediaLineInfo(MediaInfoType.AUDIO, mid, true, false);
    }

    public static Version defaultVersion() {
        return new Version(0);
    }

    public static Origin defaultOrigin(String username, InetAddress inetAddress) {
        if (StringUtils.isEmpty(username)) {
            username = "-";
        }
        AddressType addressType;
        if (inetAddress instanceof Inet4Address) {
            addressType = AddressType.IP4;
        } else {
            addressType = AddressType.IP6;
        }

        return new Origin(username, generateSessionId(), 0, NetworkType.IN, addressType, inetAddress.getHostAddress()); // 默认值为 1
    }


    public static long generateSessionId() {
        return ThreadLocalRandom.current().nextLong();
    }

    public static SessionName defaultSessionName(String value) {
        if (StringUtils.isEmpty(value)) {
            value = "-";
        }
        return new SessionName(value);
    }

    public static Timing defaultTiming() {
        return new Timing(0, 0);
    }

    public static Bundle defaultBundle() {
        return new Bundle();
    }

    public static MSid defaultMsid() {
        return new MSid(MediaStreamType.WMS, null, null);
    }

    public static ExtMapAllowMixed defaultExtMapAllowMixed(Boolean value) {
        if (value == null) {
            value = true;
        }
        return new ExtMapAllowMixed(value);
    }


    /**
     * 按 Offer 优先级追加默认视频格式，每个主载荷后紧跟其 RTX。
     * @param videoRtpPayloads 接收默认格式的可变列表
     */
    public static void defaultVideoRtpPayload(List<RtpPayload> videoRtpPayloads) {
        // 主载荷与 RTX 按默认优先级成组追加。
        VideoPayload.addPair(videoRtpPayloads, CodecType.AV1, 45, 46, AV1Parameters.DEFAULT);

        // 同组的第二个 PT 用于重传，apt 从主载荷取得。
        VideoPayload.addPair(videoRtpPayloads, CodecType.VP9, 98, 99,
                new VP9Parameters(VP9Parameters.Profile.PROFILE_0, true));
        VideoPayload.addPair(videoRtpPayloads, CodecType.VP9, 100, 101,
                new VP9Parameters(VP9Parameters.Profile.PROFILE_2, true));

        VideoPayload.addPair(videoRtpPayloads, CodecType.VP8, 96, 97, new VP8Parameters(null, null));

        // 保留既有优先级，RTX 编号不要求与主 PT 连续。
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 103, 104,
                h264Parameters(Profile.BASELINE, PacketizationMode.NON_INTERLEAVED));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 107, 108,
                h264Parameters(Profile.BASELINE, PacketizationMode.SINGLE_NAL));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 109, 114,
                h264Parameters(Profile.CONSTRAINED_BASELINE, PacketizationMode.NON_INTERLEAVED));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 115, 116,
                h264Parameters(Profile.CONSTRAINED_BASELINE, PacketizationMode.SINGLE_NAL));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 117, 118,
                h264Parameters(Profile.MAIN, PacketizationMode.NON_INTERLEAVED));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 39, 40,
                h264Parameters(Profile.MAIN, PacketizationMode.SINGLE_NAL));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 119, 120,
                h264Parameters(Profile.HIGH, PacketizationMode.NON_INTERLEAVED));

        // 在原有格式之后追加 f4001f，两种分包模式分别绑定独立的 RTX。
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 41, 42,
                h264Parameters(Profile.HIGH_444_PREDICTIVE, PacketizationMode.NON_INTERLEAVED));
        VideoPayload.addPair(videoRtpPayloads, CodecType.H264, 43, 44,
                h264Parameters(Profile.HIGH_444_PREDICTIVE, PacketizationMode.SINGLE_NAL));
    }

    /**
     * 为默认 H.264 格式统一设置级别及非对称协商能力。
     * @param profile 编码规格
     * @param mode 分包模式
     * @return 默认支持级别 3.1 的 H.264 参数
     */
    private static H264Parameters h264Parameters(Profile profile, PacketizationMode mode) {
        return new H264Parameters(profile, H264Parameters.Level.LEVEL_3_1, mode, true, Map.of());
    }

    public static void defaultAudioRtpPayload(List<RtpPayload> audioRtpPayloads) {
        RtpPayload opusRtpPayload = defaultOpus();
        RtpPayload opusRedRtpPayload = defaultOpusRed();
        audioRtpPayloads.add( opusRtpPayload);
        audioRtpPayloads.add( opusRedRtpPayload);

    }

    /**
     * 构造 OPUS 载荷参数，编码名称统一取自 CodecType。
     * @return 包含编码名称和格式参数的 RTP 载荷
     */
    public static RtpPayload defaultOpus() {
        RtpPayload rtpPayload = new RtpPayload();
        rtpPayload.setPayloadType(OPUS_PT);
        // 使用稳定的协议名称，避免枚举重命名影响 SDP。
        rtpPayload.setEncodingName(CodecType.OPUS.getEncodingName());
        rtpPayload.setClockRate(48000);
        rtpPayload.setChannels(2);
        rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.TRANSPORT_CC));
        // 由 Opus 处理器生成默认格式属性，避免在 PT 表中重复维护协议参数名。
        rtpPayload.setFmtp(CodecHandlerRegistry.toFmtpAttributes(CodecType.OPUS, OpusParameters.DEFAULT_OFFER));
        return rtpPayload;
    }

    /**
     * 构造 RED 载荷参数，编码名称统一取自 CodecType。
     * @return 包含编码名称和格式参数的 RTP 载荷
     */
    public static RtpPayload defaultOpusRed() {
        RtpPayload rtpPayload = new RtpPayload();
        rtpPayload.setPayloadType(63);
        // 使用稳定的协议名称，避免枚举重命名影响 SDP。
        rtpPayload.setEncodingName(CodecType.RED.getEncodingName());
        rtpPayload.setClockRate(48000);
        rtpPayload.setChannels(2);

        // 保留默认的两层 Opus 声明，两个位置均关联同一主载荷。
        RedParameters parameters = new RedParameters(List.of(OPUS_PT, OPUS_PT));
        rtpPayload.setFmtp(CodecHandlerRegistry.toFmtpAttributes(CodecType.RED, parameters));
        return rtpPayload;
    }
}
