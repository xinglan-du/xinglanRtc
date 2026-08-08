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
 package cn.duxinglan.media.impl.protocol.rtp;


 import io.netty.buffer.ByteBuf;
 import lombok.Getter;
 import lombok.extern.slf4j.Slf4j;

 import java.util.ArrayList;
 import java.util.List;

 /**
  * 表示 RTP 固定头之后的单个 Header Extension 块。
  * <p>
  * {@code lengthInWords} 遵循 RFC 3550 第 5.3.1 节，单位为 32 位字且不包含 4 字节扩展头。
  */
 @Slf4j
 public final class RtpExtension {


     /**
      * profile 对应的 RFC 8285 元素编码格式。
      */
     @Getter
     private final ExtensionElementType profileType;

     /**
      * 按元素在报文中的顺序保存解析结果。
      */
     private final List<ExtensionElement> extensionElements = new ArrayList<>();

     /**
      * 创建并解析一个 RTP Header Extension 块。
      *
      * @param profile 16 位无符号扩展 profile
      * @param data    不包含 4 字节扩展头的原始扩展数据
      */
     public RtpExtension(int profile, ByteBuf data) {
         this.profileType = ExtensionElementType.fromProfile(profile);
         if (this.profileType == ExtensionElementType.ONE_BYTE) {
             parseOneByteExtension(data);
         } else if (this.profileType == ExtensionElementType.TWO_BYTE) {
             parseTwoByteExtension(data);
         }
     }

     /**
      * 使用已经结构化的扩展元素创建 RTP Header Extension。
      *
      * @param profile           RFC 8285 扩展 profile
      * @param extensionElements 待发送的扩展元素
      */
     public RtpExtension(int profile, List<ExtensionElement> extensionElements) {
         this.profileType = ExtensionElementType.fromProfile(profile);
         this.extensionElements.addAll(extensionElements);
     }

     /**
      * 按 RFC 8285 第 4.2 节解析 one-byte 扩展元素，并推进输入缓冲区的读索引。
      *
      * @param data 完整的扩展数据区域
      */
     private void parseOneByteExtension(ByteBuf data) {
         while (data.isReadable()) {
             int header = data.readUnsignedByte();
             int id = header >>> 4;

             // ID 0 是 padding；ID 15 表示停止解析剩余扩展区域
             if (id == 0) {
                 continue;
             }
             if (id == 15) {
                 return;
             }
             int elementLength = (header & 0x0F) + 1;
             if (data.readableBytes() < elementLength) {
                 log.warn("RTP one-byte扩展元素长度不足，id:{},声明长度:{},剩余长度:{}",
                         id, elementLength, data.readableBytes());
                 return;
             }

             byte[] elementData = new byte[elementLength];
             data.readBytes(elementData);
             extensionElements.add(new ExtensionElement(id, elementLength, elementData));
         }
     }

     /**
      * 按 RFC 8285 第 4.3 节解析 two-byte 扩展元素，并推进输入缓冲区的读索引。
      *
      * @param data 完整的扩展数据区域
      */
     private void parseTwoByteExtension(ByteBuf data) {
         while (data.isReadable()) {
             int id = data.readUnsignedByte();
             // ID 0 是单字节 padding，不携带 length 字段
             if (id == 0) {
                 continue;
             }
             if (!data.isReadable()) {
                 log.warn("RTP two-byte扩展元素缺少长度字段，id:{}", id);
                 return;
             }

             int elementLength = data.readUnsignedByte();
             if (data.readableBytes() < elementLength) {
                 log.warn("RTP two-byte扩展元素长度不足，id:{},声明长度:{},剩余长度:{}",
                         id, elementLength, data.readableBytes());
                 return;
             }

             byte[] elementData = new byte[elementLength];
             data.readBytes(elementData);
             extensionElements.add(new ExtensionElement(id, elementLength, elementData));
         }
     }


     /**
      * 获取扩展数据占用的 32 位字数量。
      *
      * @return 扩展数据的 32 位字数量
      */
     public int getLengthInWords() {
         return RtpExtensionUtils.calculateLengthInWords(this);
     }


     /**
      * 获取已经解析的扩展元素。
      *
      * @return 不可修改的扩展元素列表
      */
     public List<ExtensionElement> getExtensionElements() {
         return List.copyOf(extensionElements);
     }

 }
