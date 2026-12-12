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
package cn.duxinglan.sdp.parse.media.parser;

import cn.duxinglan.sdp.entity.type.MediaDirectionType;
import cn.duxinglan.sdp.entity.MediaDescription;
import cn.duxinglan.sdp.entity.media.ExtMap;
import cn.duxinglan.sdp.parse.media.MediaLineParser;
import cn.duxinglan.sdp.parse.session.parser.ExtMapAllowMixedExpandParser;

/** 解析 RFC 8285 的扩展 ID、方向、URI 和附加参数。 */
@lombok.extern.slf4j.Slf4j
public class ExtMapLineParser extends MediaLineParser {

    /** SDP 扩展映射属性名。 */
    public static final String KEY = "extmap";

    /** 媒体级混合扩展格式属性名，与会话级声明共用。 */
    private static final String ALLOW_MIXED_KEY = ExtMapAllowMixedExpandParser.KEY;


    /** @return 本解析器处理的属性名 */
    @Override
    public String[] getLineStartWith() {
        return new String[]{KEY, ALLOW_MIXED_KEY};
    }

    /**
     * 解析扩展映射，非法输入在进入协商状态前拒绝。
     * @param mediaDescription 所属媒体行
     * @param key 属性名称
     * @param value 属性内容
     * @return 解析成功时为 true
     * @throws IllegalArgumentException 格式或 ID、方向无效时抛出
     */
    @Override
    protected boolean parse(MediaDescription mediaDescription, String key, String value) {
        if (ALLOW_MIXED_KEY.equals(key)) {
            mediaDescription.setExtMapAllowMixed(true);
            return true;
        }
        try {
            // 附加参数保留为整体，避免参数内空白被错误拆成 URI。
            String[] parts = value.trim().split("\\s+", 3);
            String[] identifier = parts[0].split("/", -1);
            int id = Integer.parseInt(identifier[0]);
            // 媒体行方向可能在 extmap 之后解析，先保留省略状态。
            MediaDirectionType direction = identifier.length == 1
                    ? null
                    : MediaDirectionType.fromValue(identifier[1]);
            if (parts.length < 2 || identifier.length > 2 || id < 1 || id > 255 || (identifier.length == 2 && direction == null)
                    || mediaDescription.getExtMap().containsKey(id)) {
                log.warn("SDP extmap 的 ID、方向或 URI 非法或重复，id:{}", id);
                throw new IllegalArgumentException("扩展 ID、方向或 URI 无效，或 ID 重复");
            }
            mediaDescription.addExtMap(new ExtMap(id, parts[1], direction, parts.length == 3 ? parts[2] : ""));
            return true;
        } catch (RuntimeException exception) {
            log.warn("无法解析 SDP extmap，属性:{}", key, exception);
            throw new IllegalArgumentException("无效的 extmap 属性", exception);
        }
    }
}
