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

 /** 创建基于媒体行协商结果的 RTP 扩展格式选择器。 */
 public class RtpExtensionProfileFactory {

     /** 工具类不允许实例化。 */
     private RtpExtensionProfileFactory() {
     }

     /**
      * 创建动态读取当前协商结果的选择器，避免缓存旧 Answer。
      * @param outboundMediaContext 所属下行传输上下文
      * @param mediaLineContext 当前下行媒体行
      * @return 扩展格式选择器
      */
     public static RtpExtensionProfileSelector create(OutboundMediaContext outboundMediaContext,
             OutboundMediaContext.OutboundMediaLineContext mediaLineContext) {
         return new NegotiatedRtpExtensionProfileSelector(mediaLineContext);
     }
 }
