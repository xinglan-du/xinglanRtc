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
package cn.duxinglan.media.impl.protocol.rtp.payload;

import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/** 读取 SDP fmtp 中可缺省的十进制非负整数。 */
@Slf4j
final class FmtpNumbers {

    /** 仅提供协议字段解析方法。 */
    private FmtpNumbers() {
    }

    /**
     * 只在字段缺省时使用默认值，非法文本不得回退为有效配置。
     * @param fmtp 原始格式声明
     * @param name 协议参数名
     * @param fallback 缺省值，允许为空
     * @return 字段值或约定的缺省值
     * @throws IllegalArgumentException 非十进制数字或超出整数范围时抛出
     */
    static @Nullable Integer read(@Nullable FmtpAttributes fmtp, String name, @Nullable Integer fallback) {
        if (fmtp == null || !fmtp.getParams().containsKey(name)) {
            return fallback;
        }
        String value = fmtp.getParams().get(name);
        // 仅接受 ASCII 数字，不接收符号、空白及超出 Java 正整数范围的值。
        if (value == null || value.isEmpty() || !value.chars().allMatch(c -> c >= '0' && c <= '9')) {
            log.warn("SDP 数值格式无效，参数名={}", name);
            throw new IllegalArgumentException("SDP 数值格式无效：" + name);
        }
        int result = 0;
        for (int i = 0; i < value.length(); i++) {
            int digit = value.charAt(i) - '0';
            if (result > (Integer.MAX_VALUE - digit) / 10) {
                log.warn("SDP 数值超出整数范围，参数名={}", name);
                throw new IllegalArgumentException("SDP 数值越界：" + name);
            }
            result = result * 10 + digit;
        }
        return result;
    }
}
