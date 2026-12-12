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

 /** 构造 AV1 主媒体及 RTX 的默认 SDP 载荷参数。 */
 public class AV1Payload {

  /**
   * 构造 AV1 载荷参数，编码名称统一取自 CodecType。
   * @return 包含编码名称和格式参数的 RTP 载荷
   */
  public static RtpPayload defaultAV1RtpPayload() {
   RtpPayload rtpPayload = new RtpPayload();
   rtpPayload.setPayloadType(45);
   // 使用稳定的协议名称，避免枚举重命名影响 SDP。
      rtpPayload.setEncodingName(CodecType.AV1.getEncodingName());
   rtpPayload.setClockRate(90000);
   rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
   rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
   rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));

   FmtpAttributes fmtpAttributes = new FmtpAttributes();
   fmtpAttributes.putParam("level-idx", "5");
   fmtpAttributes.putParam("profile", "0");
   fmtpAttributes.putParam("tier", "0");

   rtpPayload.setFmtp(fmtpAttributes);

   return rtpPayload;
  }

  /**
   * 构造 RTX 载荷参数，编码名称统一取自 CodecType。
   * @return 包含编码名称和格式参数的 RTP 载荷
   */
  public static RtpPayload defaultAV1RtxRtpPayload() {
   RtpPayload rtpPayload = new RtpPayload();
   rtpPayload.setPayloadType(46);
   // 使用稳定的协议名称，避免枚举重命名影响 SDP。
      rtpPayload.setEncodingName(CodecType.RTX.getEncodingName());
   rtpPayload.setClockRate(90000);
   rtpPayload.setFmtp(new FmtpAttributes(45));
   return rtpPayload;
  }

 }
