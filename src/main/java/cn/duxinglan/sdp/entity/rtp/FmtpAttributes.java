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
package cn.duxinglan.sdp.entity.rtp;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.stream.Collectors;
import java.util.Map;

/** 保存单个 PT 的原始 SDP 格式属性，分别表示 RTX 关联和 RED 编号序列。 */
@Data
public class FmtpAttributes {


    /** RED 各层的 7 位无符号 PT，按声明顺序保存，空列表表示没有 RED 声明。 */
    private List<Integer> redPayloadTypes = List.of();

    /** RTX 关联的主媒体 PT，无符号 7 位，未声明时为空。 */
    private Integer associatedPayloadType;

    private final Map<String, String> params = new LinkedHashMap<>();

    public FmtpAttributes() {
    }

    public FmtpAttributes(Integer associatedPayloadType) {
        this.associatedPayloadType = associatedPayloadType;
    }

    public void putParam(String key, String value) {
        params.put(key.toLowerCase(Locale.ROOT), value);
    }



    /**
     * 输出单条 fmtp 的格式部分，保留键值参数顺序。
     * @return 格式文本，无需输出时为空字符串
     */
    public String formatParameters() {
        // RFC 2198 第 5 节使用斜线分隔 RED 编号，重复值代表不同冗余层。
        if (!redPayloadTypes.isEmpty()) {
            return redPayloadTypes.stream().map(String::valueOf).collect(Collectors.joining("/"));
        }
        // RFC 4588 第 8 节将 apt 和 rtx-time 放在同一行。
        StringJoiner fields = new StringJoiner(";");
        if (associatedPayloadType != null) {
            fields.add("apt=" + associatedPayloadType);
        }
        params.forEach((name, value) -> fields.add(name + "=" + value));
        return fields.toString();
    }
}
