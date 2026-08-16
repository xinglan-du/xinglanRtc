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
 package cn.duxinglan.media.impl.protocol.rtp.extension;


 import cn.duxinglan.media.impl.context.OutboundMediaContext;

 public class RtpExtensionProfileFactory {

     private RtpExtensionProfileFactory() {
     }

     public static RtpExtensionProfileSelector create(OutboundMediaContext outboundMediaContext, OutboundMediaContext.OutboundMediaLineContext mediaLineContext) {

         boolean extMapAllowMixed = outboundMediaContext.isExtMapAllowMixed();
         //TODO 这里需要根据sdp交互和媒体行的配置来决定是否允许混合扩展映射 我这里先默认携带后续有更新再做处理


//         return new DefaultRtpExtensionProfileSelector();
         return new MixedProfileSelector();
     }
 }
