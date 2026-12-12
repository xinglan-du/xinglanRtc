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


 import cn.duxinglan.sdp.entity.rtp.*;

 /**
  * 定义服务端默认 SDP 中 VP9 主媒体载荷及其 RTX 载荷。
  */
 public class VP9Payload {

     public static RtpPayload defaultVp9Pt98RtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(98);
         rtpPayload.setEncodingName("VP9");
         rtpPayload.setClockRate(90000);
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));

         FmtpAttributes fmtpAttributes = new FmtpAttributes();
         fmtpAttributes.putParam("profile-id", "0");

         rtpPayload.setFmtp(fmtpAttributes);

         return rtpPayload;
     }

     public static RtpPayload defaultVp9Pt99RtxRtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(99);
         rtpPayload.setEncodingName("rtx");
         rtpPayload.setClockRate(90000);
         rtpPayload.setFmtp(new FmtpAttributes(98));
         return rtpPayload;
     }


     public static RtpPayload defaultVp9Pt100RtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(100);
         rtpPayload.setEncodingName("VP9");
         rtpPayload.setClockRate(90000);
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));

         FmtpAttributes fmtpAttributes = new FmtpAttributes();
         fmtpAttributes.putParam("profile-id", "2");

         rtpPayload.setFmtp(fmtpAttributes);

         return rtpPayload;
     }

     /**
      * 创建 VP9 Profile 2 的 RTX 载荷定义。
      * @return PT 为 101、关联主媒体载荷 PT 为 100 的 RTX 格式
      */
     public static RtpPayload defaultVp9Pt101RtxRtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         // PT 99 已分配给 Profile 0 的 RTX，重复使用会覆盖该格式的 apt。
         rtpPayload.setPayloadType(101);
         rtpPayload.setEncodingName("rtx");
         rtpPayload.setClockRate(90000);
         rtpPayload.setFmtp(new FmtpAttributes(100));
         return rtpPayload;
     }
 }
