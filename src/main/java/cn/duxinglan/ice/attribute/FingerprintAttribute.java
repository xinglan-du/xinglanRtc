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
package cn.duxinglan.ice.attribute;

import io.netty.buffer.ByteBuf;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class FingerprintAttribute extends Attribute {

    public static final int length = 4;

    private long fingerprint;

/*
    @Override
    protected void onValueChange(ByteBuf value) {
        this.fingerprint = value.readUnsignedInt();
    }
*/

    public FingerprintAttribute() {
        super(AttributeType.FINGERPRINT);
    }

    @Override
    void write(ByteBuf byteBuf) {
        byteBuf.writeInt((int) fingerprint);
    }

    @Override
    public void decodeAttribute(ByteBuf data, int offset, int length) {
        this.fingerprint = data.getUnsignedInt(offset);
    }


}
