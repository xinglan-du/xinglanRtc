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
package cn.duxinglan.media.core.transport;

import cn.duxinglan.media.transport.udp.BasePacket;

/**
 * 在所属媒体会话的固定执行器内同步编码并提交媒体数据报。
 * 调用方负责进入所属会话执行器，实现方不额外调度输入包的处理。
 */
public interface MediaPacketSender {

    /**
     * 同步完成编码及必要的加密，并将独立的输出缓冲区提交给发送队列。
     * 输入包及其缓冲区仍归调用方所有，调用期间必须保持有效且不被并发修改。
     * 实现方不 retain 或释放输入，正常返回后不再依赖输入包。
     * 输出引用由实现方释放或移交发送队列；方法返回不代表网络发送成功。
     *
     * @param packet 调用期间有效的待发送媒体包
     */
    void sendMediaPacket(BasePacket packet);
}
