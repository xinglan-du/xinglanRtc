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

import cn.duxinglan.sdp.entity.type.CodecType;
import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
import cn.duxinglan.media.impl.webrtc.sdp.payload.AV1Payload;
import cn.duxinglan.media.impl.webrtc.sdp.payload.H264Payload;
import cn.duxinglan.media.impl.webrtc.sdp.payload.VP8Payload;
import cn.duxinglan.media.impl.webrtc.sdp.payload.VP9Payload;
import cn.duxinglan.sdp.entity.media.*;
import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
import cn.duxinglan.sdp.entity.rtp.RtcpFeedback;
import cn.duxinglan.sdp.entity.rtp.RtcpFeedbackType;
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.session.*;
import cn.duxinglan.sdp.entity.type.*;
import org.apache.commons.lang3.StringUtils;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * WebrtcSdpDefault 是一个工具类，提供了在 WebRTC 会话描述协议 (SDP) 上的默认值设置和工厂方法。
 * 这些方法广泛应用于构建 WebRTC SDP 数据结构以及生成默认配置。
 */
public class WebrtcSdpDefault {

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


    public static void defaultVideoRtpPayload(List<RtpPayload> videoRtpPayloads) {
        //AV1
        RtpPayload av1RtpPayload = AV1Payload.defaultAV1RtpPayload();
        RtpPayload av1RtxRtpPayload = AV1Payload.defaultAV1RtxRtpPayload();
        videoRtpPayloads.add(av1RtpPayload);
        videoRtpPayloads.add(av1RtxRtpPayload);

        //VP9 1
        RtpPayload vp998RtpPayload = VP9Payload.defaultVp9Pt98RtpPayload();
        RtpPayload vp999RtxRtpPayload = VP9Payload.defaultVp9Pt99RtxRtpPayload();
        videoRtpPayloads.add(vp998RtpPayload);
        videoRtpPayloads.add(vp999RtxRtpPayload);
        //VP9 2
        RtpPayload vp9100RtpPayload = VP9Payload.defaultVp9Pt100RtpPayload();
        RtpPayload vp9101RtxRtpPayload = VP9Payload.defaultVp9Pt101RtxRtpPayload();
        videoRtpPayloads.add(vp9100RtpPayload);
        videoRtpPayloads.add(vp9101RtxRtpPayload);

        //VP8
        RtpPayload vp8RtpPayload = VP8Payload.defaultVp8RtpPayload();
        RtpPayload vp8RtxRtpPayload = VP8Payload.defaultVp8RtxRtpPayload();
        videoRtpPayloads.add(vp8RtpPayload);
        videoRtpPayloads.add(vp8RtxRtpPayload);

        //H264 1
        RtpPayload h264Pt103RtpPayload = H264Payload.defaultH264Pt103RtpPayload();
        RtpPayload h264Pt104RtxRtpPayload = H264Payload.defaultH264Pt104RtxRtpPayload();
        RtpPayload h264Pt107RtpPayload = H264Payload.defaultH264Pt107RtpPayload();
        RtpPayload h264Pt108RtxRtpPayload = H264Payload.defaultH264Pt108RtxRtpPayload();
        RtpPayload h264Pt109RtpPayload = H264Payload.defaultH264Pt109RtpPayload();
        RtpPayload h264Pt114RtxRtpPayload = H264Payload.defaultH264Pt114RtxRtpPayload();
        RtpPayload h264Pt115RtpPayload = H264Payload.defaultH264Pt115RtpPayload();
        RtpPayload h264Pt116RtxRtpPayload = H264Payload.defaultH264Pt116RtxRtpPayload();
        RtpPayload h264Pt117RtpPayload = H264Payload.defaultH264Pt117RtpPayload();
        RtpPayload h264Pt118RtxRtpPayload = H264Payload.defaultH264Pt118RtxRtpPayload();
        RtpPayload h264Pt39RtpPayload = H264Payload.defaultH264Pt39RtpPayload();
        RtpPayload h264Pt40RtxRtpPayload = H264Payload.defaultH264Pt40RtxRtpPayload();
        RtpPayload h264Pt119RtpPayload = H264Payload.defaultH264Pt119RtpPayload();
        RtpPayload h264Pt120RtxRtpPayload = H264Payload.defaultH264Pt120RtxRtpPayload();

        videoRtpPayloads.add(h264Pt103RtpPayload);
        videoRtpPayloads.add(h264Pt104RtxRtpPayload);
        videoRtpPayloads.add(h264Pt107RtpPayload);
        videoRtpPayloads.add(h264Pt108RtxRtpPayload);
        videoRtpPayloads.add(h264Pt109RtpPayload);
        videoRtpPayloads.add(h264Pt114RtxRtpPayload);
        videoRtpPayloads.add(h264Pt115RtpPayload);
        videoRtpPayloads.add(h264Pt116RtxRtpPayload);
        videoRtpPayloads.add(h264Pt117RtpPayload);
        videoRtpPayloads.add(h264Pt118RtxRtpPayload);
        videoRtpPayloads.add(h264Pt39RtpPayload);
        videoRtpPayloads.add(h264Pt40RtxRtpPayload);
        videoRtpPayloads.add(h264Pt119RtpPayload);
        videoRtpPayloads.add(h264Pt120RtxRtpPayload);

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
        rtpPayload.setPayloadType(111);
        // 使用稳定的协议名称，避免枚举重命名影响 SDP。
        rtpPayload.setEncodingName(CodecType.OPUS.getEncodingName());
        rtpPayload.setClockRate(48000);
        rtpPayload.setChannels(2);
        rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.TRANSPORT_CC));
        FmtpAttributes fmtp = new FmtpAttributes();
        fmtp.putParam("minptime", "10");
        fmtp.putParam("useinbandfec", "1");
        rtpPayload.setFmtp(fmtp);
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

        FmtpAttributes fmtp = new FmtpAttributes();
        fmtp.setAssociatedPayloadType(111);
        fmtp.setCompatibleSwitch(true);
        rtpPayload.setFmtp(fmtp);
        return rtpPayload;
    }
}
