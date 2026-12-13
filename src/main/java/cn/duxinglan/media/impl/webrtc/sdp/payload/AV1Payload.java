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
 import cn.duxinglan.media.impl.protocol.rtp.payload.AV1Parameters;
 import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import cn.duxinglan.sdp.entity.type.CodecType;

 import java.util.List;

 /** 构造 AV1 默认主载荷及其 RTX。 */
 public class AV1Payload {

     /**
      * 按主媒体和重传的顺序追加 AV1 格式。
      * @param payloads 视频格式列表
      * @param payloadType 主媒体 PT
      * @param rtxPayloadType 重传 PT
      */
     public static void addAV1(List<RtpPayload> payloads, int payloadType, int rtxPayloadType) {
         // 显式声明 Main Profile、Level 3.1 和 Main Tier。
         FmtpAttributes fmtp = CodecHandlerRegistry.toFmtpAttributes(CodecType.AV1, AV1Parameters.DEFAULT);
         VideoPayload.addPair(payloads, CodecType.AV1, payloadType, rtxPayloadType, fmtp);
     }
 }
