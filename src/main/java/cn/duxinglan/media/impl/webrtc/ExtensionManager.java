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
 package cn.duxinglan.media.impl.webrtc;


 import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;
 import lombok.Getter;

 import java.util.HashMap;
 import java.util.Map;
 import java.util.Optional;

 public class ExtensionManager {

     @Getter
     private Map<Integer, Extension> extensionMap = new HashMap<>();

     @Getter
     private Map<ExtensionType, Extension> extensionTypeMap = new HashMap<>();


     public Optional<Integer> typeToId(ExtensionType type) {
         return Optional.ofNullable(extensionTypeMap.get(type)).map(Extension::extensionId);
     }

     public Optional<ExtensionType> idToType(Integer id) {
         return Optional.ofNullable(extensionMap.get(id)).map(Extension::value);
     }

     public void put(Extension extension) {
         extensionMap.put(extension.extensionId(), extension);
         extensionTypeMap.put(extension.value(), extension);
     }

     public void remove(Integer extensionId) {
         Extension extension = extensionMap.remove(extensionId);
         if (extension != null) {
             extensionTypeMap.remove(extension.value());
         }
     }

     public void remove(ExtensionType type) {
         Extension extension = extensionTypeMap.remove(type);
         if (extension != null) {
             extensionMap.remove(extension.extensionId());
         }
     }

     public void remove(Extension extension) {
         extensionMap.remove(extension.extensionId());
         extensionTypeMap.remove(extension.value());
     }
 }
