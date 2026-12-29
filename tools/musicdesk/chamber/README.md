# 星钟乐谱的本地音色

这里存放的是供编辑器按音符调用的单音采样。新编曲的旋律、节奏、声部和力度保存在 [arranged](../arranged/) 的 JSON 和 MIDI 文件里。游戏只使用渲染好的三首 Ogg。

- 钢琴、竖琴、弦乐、圆号、钟琴和部分打击乐来自 [Versilian Studios · VSCO 2 Community Edition](https://versilian-studios.com/vsco-community/)，可查看[样本仓库与 CC0 声明](https://github.com/sgossner/VSCO-2-CE)。录音由 Sam Gossner、Simon Dalzell 制作，Elan Hickler / Soundemote 负责采样切分。
- 电吉他的拨弦单音来自 [Karoryfer Samples · Emilyguitar](https://github.com/sfzinstruments/karoryfer.emilyguitar)。音库采用 [CC0](https://shop.karoryfer.com/pages/free-samples)。编辑器按乐谱重放单音，并计算失真、音箱滤波和弦间的起音差。

两套音库都采用 [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)。本项目选取了 157 个单音，经裁剪、重采样、音高校准、响度处理和压缩得到 `chamber.ogg`。这是单声道 32 kHz 的乐器音库。成曲输出为双声道 48 kHz。

[index.json](index.json) 中每条记录依次给出校准后的 MIDI 音高、起始采样点、采样长度和原文件路径。以 `Emilyguitar/` 开头的路径指向 Emilyguitar 仓库，其余路径指向 VSCO 2 CE。演奏时由 [chamber.py](../chamber.py) 根据曲谱拼合起音、延音和混响。
