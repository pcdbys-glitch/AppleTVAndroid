# AppleCMS V10 首页数据助手插件

目录 `apptvhome` 上传到网站根目录的 `addons/` 下，后台启用插件后，可在插件列表点击“进入插件”打开可视化配置页，也可直接访问后台地址：\n\n`https://你的域名/index.php/addons/apptvhome/admin/index`\n\n配置页可选择首页一级分类、设置推荐等级、幻灯片数量、每类展示数量和缓存时间。配置页需要先登录 AppleCMS 后台。\n\n客户端接口地址：

`https://你的域名/index.php/addons/apptvhome/api/index`

如站点使用 PATH_INFO 兼容模式，可尝试：

`https://你的域名/index.php?s=/addons/apptvhome/api/index`

默认读取推荐等级 9 的影片作为首页幻灯片，优先使用 `vod_pic_slide`；读取所有启用的一级分类。插件配置可调整推荐等级、幻灯片数量、首页分类影片数量、分类ID白名单和缓存秒数。

插件不修改 AppleCMS 核心文件。请先备份网站，再上传并启用。若接口返回错误，请提供接口返回内容和 AppleCMS 版本，以便兼容你的具体发行版。
