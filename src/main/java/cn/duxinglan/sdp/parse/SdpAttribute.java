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
package cn.duxinglan.sdp.parse;

/**
 * 已去掉 a= 前缀的 SDP 属性。
 * @param key 属性名
 * @param value 属性值，无冒号时沿用属性名
 */
public record SdpAttribute(String key, String value) {

    /**
     * 拆分会话级和媒体级属性，保留无值属性的原有分派约定。
     * @param content 已去掉前缀和首尾空白的属性内容
     * @return 属性名和传给子解析器的值
     */
    public static SdpAttribute parse(String content) {
        // RFC 8866 第 5.13 节：仅第一个冒号分隔名称和值，指纹等内容可能含有其他冒号。
        int separator = content.indexOf(':');
        if (separator < 0) {
            return new SdpAttribute(content, content);
        }
        return new SdpAttribute(content.substring(0, separator).trim(), content.substring(separator + 1).trim());
    }
}
