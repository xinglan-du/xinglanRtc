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
 import cn.duxinglan.media.impl.protocol.rtp.payload.H264CodecHandler;
 import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters;
 import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.Level;
 import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.PacketizationMode;
 import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.Profile;
 import cn.duxinglan.sdp.entity.type.CodecType;
 import java.util.List;
 import java.util.Map;
 import cn.duxinglan.sdp.entity.rtp.*;

 /** 构造 H264 主媒体及 RTX 的默认 SDP 载荷参数。 */
 public class H264Payload {


     /**
      * 追加 H264 默认主载荷及对应的 RTX。
      * @param payloads 视频格式列表
      * @param payloadType 主媒体 PT
      * @param rtxPayloadType 重传 PT
      * @param profile 编码子配置
      * @param mode 分包模式
      */
     public static void addH264(List<RtpPayload> payloads, int payloadType, int rtxPayloadType,
                                Profile profile, PacketizationMode mode) {
         // 默认 Offer 统一使用 Level 3.1 并允许级别不对称。
         H264Parameters parameters = new H264Parameters(profile, Level.LEVEL_3_1, mode, true, Map.of());
         FmtpAttributes fmtp = CodecHandlerRegistry.toFmtpAttributes(CodecType.H264, parameters);
         VideoPayload.addPair(payloads, CodecType.H264, payloadType, rtxPayloadType, fmtp);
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
         // 保留旧接口的可选参数语义，未传入的字段不补写到 SDP。
         return VideoPayload.primary(CodecType.H264, payloadType,
                 H264CodecHandler.explicitAttributes(levelAsymmetryAllowed, packetizationMode, profileLevelId));
     }

     /**
      * 构造 RTX 载荷参数，编码名称统一取自 CodecType。
      * @param payloadType 当前载荷的 PT 编号
      * @param associatedPayloadType RTX 对应主媒体的 PT 编号
      * @return 包含编码名称和格式参数的 RTP 载荷
      */
     public static RtpPayload defaultH264RtxRtpPayload(int payloadType, int associatedPayloadType) {
         return VideoPayload.rtx(payloadType, associatedPayloadType);
     }
 }
