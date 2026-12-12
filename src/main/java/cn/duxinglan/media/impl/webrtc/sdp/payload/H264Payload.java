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
 package cn.duxinglan.media.impl.webrtc.sdp.payload;


 import cn.duxinglan.sdp.entity.type.CodecType;
 import cn.duxinglan.sdp.entity.rtp.*;

 /** 构造 H264 主媒体及 RTX 的默认 SDP 载荷参数。 */
 public class H264Payload {


     public static RtpPayload defaultH264Pt103RtpPayload() {
         return defaultH264RtpPayload(103, "1", "1", "42001f");
     }

     public static RtpPayload defaultH264Pt104RtxRtpPayload() {
         return defaultH264RtxRtpPayload(104, 103);
     }

     public static RtpPayload defaultH264Pt107RtpPayload() {
         return defaultH264RtpPayload(107, "1", "0", "42001f");
     }

     public static RtpPayload defaultH264Pt108RtxRtpPayload() {
         return defaultH264RtxRtpPayload(108, 107);
     }

     public static RtpPayload defaultH264Pt109RtpPayload() {
         return defaultH264RtpPayload(109, "1", "1", "42e01f");
     }

     public static RtpPayload defaultH264Pt114RtxRtpPayload() {
         return defaultH264RtxRtpPayload(114, 109);
     }

     public static RtpPayload defaultH264Pt115RtpPayload() {
         return defaultH264RtpPayload(115, "1", "0", "42e01f");
     }

     public static RtpPayload defaultH264Pt116RtxRtpPayload() {
         return defaultH264RtxRtpPayload(116, 115);
     }


     public static RtpPayload defaultH264Pt117RtpPayload() {
         return defaultH264RtpPayload(117, "1", "1", "4d001f");
     }

     public static RtpPayload defaultH264Pt118RtxRtpPayload() {
         return defaultH264RtxRtpPayload(118, 117);
     }

     public static RtpPayload defaultH264Pt39RtpPayload() {
         return defaultH264RtpPayload(39, "1", "0", "4d001f");
     }

     public static RtpPayload defaultH264Pt40RtxRtpPayload() {
         return defaultH264RtxRtpPayload(40, 39);
     }

     public static RtpPayload defaultH264Pt119RtpPayload() {
         return defaultH264RtpPayload(119, "1", "1", "64001f");
     }

     public static RtpPayload defaultH264Pt120RtxRtpPayload() {
         return defaultH264RtxRtpPayload(120, 119);
     }


     /**
      * 构造 H264 载荷参数，编码名称统一取自 CodecType。
      * @param payloadType 当前载荷的 PT 编号
      * @param levelAsymmetryAllowed 是否允许不对称编码级别，可为 null
      * @param packetizationMode H.264 分包模式，可为 null
      * @param profileLevelId H.264 Profile 与级别参数，可为 null
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultH264RtpPayload(
             int payloadType, String levelAsymmetryAllowed, String packetizationMode, String profileLevelId) {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(payloadType);
         // 使用稳定的协议名称，避免枚举重命名影响 SDP。
         rtpPayload.setEncodingName(CodecType.H264.getEncodingName());
         rtpPayload.setClockRate(90000);
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));

         FmtpAttributes fmtpAttributes = new FmtpAttributes();
         if (levelAsymmetryAllowed != null) {
             fmtpAttributes.putParam("level-asymmetry-allowed", levelAsymmetryAllowed);
         }
         if (packetizationMode != null) {
             fmtpAttributes.putParam("packetization-mode", packetizationMode);

         }
         if (profileLevelId != null) {
             fmtpAttributes.putParam("profile-level-id", profileLevelId);
         }

         rtpPayload.setFmtp(fmtpAttributes);
         return rtpPayload;
     }

     /**
      * 构造 RTX 载荷参数，编码名称统一取自 CodecType。
      * @param payloadType 当前载荷的 PT 编号
      * @param associatedPayloadType RTX 对应主媒体的 PT 编号
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultH264RtxRtpPayload(int payloadType, int associatedPayloadType) {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(payloadType);
         // 使用稳定的协议名称，避免枚举重命名影响 SDP。
         rtpPayload.setEncodingName(CodecType.RTX.getEncodingName());
         rtpPayload.setClockRate(90000);
         rtpPayload.setFmtp(new FmtpAttributes(associatedPayloadType));
         return rtpPayload;
     }

 }
