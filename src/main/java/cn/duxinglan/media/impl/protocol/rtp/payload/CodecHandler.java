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
import org.jspecify.annotations.Nullable;

/**
 * 无状态的编码参数解析、序列化与匹配策略，公共 RTP 属性由调用方校验。
 * @param <P> 当前编码的不可变参数类型
 */
public interface CodecHandler<P extends CodecParameters> {

    /**
     * 提供统一匹配入口校验参数所需的运行时类型。
     * @return 当前处理器接受的参数类型
     */
    Class<P> parameterType();

    /**
     * 解析一份格式声明，不保留可变 SDP 对象的引用。
     * @param fmtp 原始格式参数，未声明 fmtp 时为 null
     * @return 已应用协议默认值的编码参数
     * @throws IllegalArgumentException 编码参数非法时抛出
     */
    P parseParameters(@Nullable FmtpAttributes fmtp);

    /**
     * 将编码参数转换为独立的 SDP 格式属性。
     * @param parameters 结构化编码参数
     * @return 新的格式属性，无需输出 fmtp 行时返回 null
     */
    @Nullable FmtpAttributes toFmtpAttributes(P parameters);

    /**
     * 校验同一次协商的应答参数。
     * @param offer 提议的编码参数
     * @param answer 应答的编码参数
     * @return 协商匹配结果
     */
    PayloadMatchResult matchOfferAnswer(P offer, P answer);

    /**
     * 判断上行编码能否直接转发至下行。
     * @param source 发布端发送参数
     * @param target 订阅端接收参数
     * @return 转发匹配结果
     */
    PayloadMatchResult matchForwarding(P source, P target);
}
