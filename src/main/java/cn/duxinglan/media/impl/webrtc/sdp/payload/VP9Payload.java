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

 import java.util.List;

 /** 按指定配置追加 VP9 主载荷和 RTX。 */
 public class VP9Payload {

     /**
      * 追加一组显式声明 Profile 的 VP9 默认格式。
      * @param payloads 视频格式列表
      * @param payloadType 主媒体 PT
      * @param rtxPayloadType 重传 PT
      * @param profile VP9 编码配置
      */
     public static void addVP9(List<RtpPayload> payloads, int payloadType, int rtxPayloadType,
                               VP9Parameters.Profile profile) {
         // 默认 Offer 显式声明 Profile 0，保持与原有严格格式校验兼容。
         VP9Parameters parameters = new VP9Parameters(profile, true);
         FmtpAttributes fmtp = CodecHandlerRegistry.toFmtpAttributes(CodecType.VP9, parameters);
         VideoPayload.addPair(payloads, CodecType.VP9, payloadType, rtxPayloadType, fmtp);
     }
 }
