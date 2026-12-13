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


 import cn.duxinglan.media.impl.protocol.rtp.payload.CodecHandlerRegistry;
 import cn.duxinglan.media.impl.protocol.rtp.payload.VP9Parameters;
 import cn.duxinglan.sdp.entity.type.CodecType;
 import cn.duxinglan.sdp.entity.rtp.*;

 /**
  * 定义服务端默认 SDP 中 VP9 主媒体载荷及其 RTX 载荷。
  */
 public class VP9Payload {

     /**
      * 构造 VP9 载荷参数，编码名称统一取自 CodecType。
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultVp9Pt98RtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(98);
         // 使用稳定的协议名称，避免枚举重命名影响 SDP。
         rtpPayload.setEncodingName(CodecType.VP9.getEncodingName());
         rtpPayload.setClockRate(90000);
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));

         // 默认 Offer 显式声明配置，保持原有 PT 与 Profile 的对应关系。
         VP9Parameters parameters = new VP9Parameters(VP9Parameters.Profile.PROFILE_0, true);
         rtpPayload.setFmtp(CodecHandlerRegistry.toFmtpAttributes(CodecType.VP9, parameters));

         return rtpPayload;
     }

     /**
      * 构造 RTX 载荷参数，编码名称统一取自 CodecType。
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultVp9Pt99RtxRtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(99);
         // 使用稳定的协议名称，避免枚举重命名影响 SDP。
         rtpPayload.setEncodingName(CodecType.RTX.getEncodingName());
         rtpPayload.setClockRate(90000);
         rtpPayload.setFmtp(new FmtpAttributes(98));
         return rtpPayload;
     }


     /**
      * 构造 VP9 载荷参数，编码名称统一取自 CodecType。
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultVp9Pt100RtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         rtpPayload.setPayloadType(100);
         // 使用稳定的协议名称，避免枚举重命名影响 SDP。
         rtpPayload.setEncodingName(CodecType.VP9.getEncodingName());
         rtpPayload.setClockRate(90000);
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
         rtpPayload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));

         // 默认 Offer 显式声明配置，保持原有 PT 与 Profile 的对应关系。
         VP9Parameters parameters = new VP9Parameters(VP9Parameters.Profile.PROFILE_2, true);
         rtpPayload.setFmtp(CodecHandlerRegistry.toFmtpAttributes(CodecType.VP9, parameters));

         return rtpPayload;
     }

     /**
      * 创建 VP9 Profile 2 的 RTX 载荷定义。
      * @return PT 为 101、关联主媒体载荷 PT 为 100 的 RTX 格式
      */
     /**
      * 构造 RTX 载荷参数，编码名称统一取自 CodecType。
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultVp9Pt101RtxRtpPayload() {
         RtpPayload rtpPayload = new RtpPayload();
         // PT 99 已分配给 Profile 0 的 RTX，重复使用会覆盖该格式的 apt。
         rtpPayload.setPayloadType(101);
         // 使用稳定的协议名称，避免枚举重命名影响 SDP。
         rtpPayload.setEncodingName(CodecType.RTX.getEncodingName());
         rtpPayload.setClockRate(90000);
         rtpPayload.setFmtp(new FmtpAttributes(100));
         return rtpPayload;
     }
 }
