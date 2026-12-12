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
 package cn.duxinglan.media.impl.context;


 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;

 import java.util.Collection;
 import java.util.Map;

 /** 提供当前协商允许接收的媒体轨道，以会话内 MID 标识轨道。 */
 public interface InboundMediaContext {


     Collection<InboundMediaLineContext> getInboundMediaLines();


     /** 一条已确认上行轨道的媒体参数。 */
     interface InboundMediaLineContext extends MediaLineContext {

         /** @return 所属会话内稳定的媒体行 MID */
         String getMid();

         long[] getAllSsrc();

         long getMainSsrc();

         MediaInfoType getMediaInfoType();

         MediaLineInfo.Info getInfo();
     }
 }
