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

 import java.util.Arrays;

 /**
  * 表示 RFC 8285 RTP Header Extension 中的一个扩展元素。
  */
 public class ExtensionElement {

     /**
      * 扩展元素的无符号标识。
      */
     private final int id;

     /**
      * 扩展元素数据的字节数。
      */
     private final int length;

     /**
      * 扩展元素数据的防御性副本。
      */
     private final byte[] data;

     /**
     * 创建一个扩展元素。
     *
      * @param id     扩展元素的无符号标识
      * @param length 扩展元素数据长度
      * @param data   扩展元素数据
      */
     public ExtensionElement(int id, int length, byte[] data) {
         this.id = id;
         this.length = length;
         this.data = Arrays.copyOf(data, data.length);
     }

     /**
      * 获取扩展元素标识。
      *
      * @return 扩展元素的无符号标识
      */
     public int getId() {
         return id;
     }

     /**
      * 获取扩展元素数据长度。
      *
      * @return 数据字节数
      */
     public int getLength() {
         return length;
     }

     /**
      * 获取扩展元素数据的副本。
      *
      * @return 扩展元素数据的防御性副本
      */
     public byte[] getData() {
         return Arrays.copyOf(data, data.length);
     }
 }
