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
package cn.duxinglan.sdp.parse.media;

import cn.duxinglan.sdp.entity.MediaDescription;


public abstract class MediaLineParser {

    /**
     * 获取该解析器支持处理的 SDP 行的起始标识符。
     *
     * @return 一个字符串，表示此解析器用来识别和处理的 SDP 行的前缀标识符。
     */
    abstract public String[] getLineStartWith();


    /**
     * 解析给定的 SDP 行并更新指定的媒体描述对象。
     *
     * @param mediaDescription 表示会话描述的对象，用于存储或更新解析后的 SDP 信息
     * @param line             表示需要解析的 SDP 行，包含键值对信息
     * @return 如果解析成功返回 true；否则返回 false
     */
    public boolean onParse(MediaDescription mediaDescription, String line) {
        String key = line.substring(0, 2).trim();
        String value = line.substring(2).trim();
        return parse(mediaDescription, key, value);
    }

    /**
     * 解析给定的 SDP 属性键和值，并将其应用到指定的媒体描述对象中。
     *
     * @param mediaDescription 表示媒体会话描述的对象，用于存储或更新解析后的 SDP 信息
     * @param key              表示 SDP 属性的键（例如 SDP 行的前缀标识符，如 "v=" 或 "o="）
     * @param value            表示键所对应的值（例如 SDP 行中键的具体内容）
     * @return 如果解析成功则返回 true，否则返回 false
     */
    public boolean onParse(MediaDescription mediaDescription, String key, String value) {
        return parse(mediaDescription, key, value);
    }

    /**
     * 解析给定的 SDP 属性键和值，并将其应用到指定的媒体描述对象中。
     *
     * @param mediaDescription 表示媒体会话描述的对象，用于存储或更新解析后的 SDP 信息
     * @param key              表示 SDP 属性的键（例如 SDP 行的前缀标识符，如 "v=" 或 "o="）
     * @param value            表示键所对应的值（例如 SDP 行中键的具体内容）
     * @return 如果解析成功则返回 true，否则返回 false
     */
    abstract protected boolean parse(MediaDescription mediaDescription, String key, String value);

}
