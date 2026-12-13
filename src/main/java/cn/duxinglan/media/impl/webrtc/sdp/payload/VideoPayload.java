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
 import cn.duxinglan.media.impl.protocol.rtp.payload.CodecParameters;
 import cn.duxinglan.media.impl.protocol.rtp.payload.RtxParameters;
 import cn.duxinglan.sdp.entity.rtp.*;
 import cn.duxinglan.sdp.entity.type.CodecType;

 import org.jspecify.annotations.Nullable;
 import java.util.List;

 /** 统一构造视频主载荷、反馈能力及 RTX 关联。 */
 public final class VideoPayload {

     /** 视频主载荷和重传载荷共用的 RTP 时钟频率，单位 Hz。 */
     private static final int CLOCK_RATE = 90000;

     /** 仅提供载荷构造方法。 */
     private VideoPayload() {
     }

     /**
      * 按主载荷、重传载荷的顺序追加一组视频格式。
      * @param payloads 视频格式列表
      * @param codecType 主编码类型
      * @param payloadType 主媒体 PT
      * @param rtxPayloadType 重传 PT
      * @param parameters 主编码的类型化参数
      * @throws IllegalArgumentException 编码尚未注册或参数类型不匹配时抛出
      */
     public static void addPair(List<RtpPayload> payloads, CodecType codecType, int payloadType,
                         int rtxPayloadType, CodecParameters parameters) {
         // 统一由对应编码处理器生成 SDP 格式属性。
         FmtpAttributes fmtp = CodecHandlerRegistry.toFmtpAttributes(codecType, parameters);
         // RFC 4588 第 8.1 节要求 apt 指向同一媒体行的主载荷 PT。
         RtpPayload primary = primary(codecType, payloadType, fmtp);
         payloads.add(primary);
         payloads.add(rtx(rtxPayloadType, primary.getPayloadType()));
     }

     /**
      * 配置主媒体的时钟与反馈能力。
      * @param codecType 主编码类型
      * @param payloadType 主媒体 PT
      * @param fmtp 独立的格式属性，允许缺省
      * @return 主媒体载荷
      */
     private static RtpPayload primary(CodecType codecType, int payloadType, @Nullable FmtpAttributes fmtp) {
         RtpPayload payload = new RtpPayload();
         payload.setPayloadType(payloadType);
         payload.setEncodingName(codecType.getEncodingName());
         payload.setClockRate(CLOCK_RATE);
         payload.setFmtp(fmtp);
         // 反馈仅声明在主载荷上，保持默认 Offer 中原有的声明顺序。
         payload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.CCM, RtcpFeedbackParam.PLI));
         payload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK));
         payload.addRtcpFb(new RtcpFeedback(RtcpFeedbackType.NACK, RtcpFeedbackParam.PLI));
         return payload;
     }

     /**
      * 构造与主媒体使用相同时钟的视频重传格式。
      * @param rtxPayloadType 重传 PT
      * @param associatedPayloadType 主媒体 PT
      * @return 包含 apt 关联的 RTX 载荷
      */
     private static RtpPayload rtx(int rtxPayloadType, int associatedPayloadType) {
         RtpPayload payload = new RtpPayload();
         payload.setPayloadType(rtxPayloadType);
         payload.setEncodingName(CodecType.RTX.getEncodingName());
         payload.setClockRate(CLOCK_RATE);
         // 默认只声明 apt，不承诺固定的重传保留时间。
         RtxParameters parameters = new RtxParameters(associatedPayloadType, null);
         payload.setFmtp(CodecHandlerRegistry.toFmtpAttributes(CodecType.RTX, parameters));
         return payload;
     }
 }
