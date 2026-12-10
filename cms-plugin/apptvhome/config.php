<?php
return array (
  0 => array (
    'name' => 'recommend_level',
    'title' => '幻灯片推荐等级',
    'type' => 'number',
    'value' => 9,
    'tip' => '默认读取后台推荐等级为9的影片。',
  ),
  1 => array (
    'name' => 'slide_limit',
    'title' => '幻灯片数量',
    'type' => 'number',
    'value' => 8,
    'tip' => '建议设置4-12部。',
  ),
  2 => array (
    'name' => 'category_limit',
    'title' => '每个首页分类影片数量',
    'type' => 'number',
    'value' => 12,
    'tip' => 'APP首页每个分类最多展示多少部影片。',
  ),
  3 => array (
    'name' => 'category_ids',
    'title' => '首页显示分类ID',
    'type' => 'text',
    'value' => '',
    'tip' => '留空表示自动显示全部启用的一级分类；如需指定，填写分类ID，英文逗号分隔。',
  ),
  4 => array (
    'name' => 'cache_seconds',
    'title' => '接口缓存秒数',
    'type' => 'number',
    'value' => 600,
    'tip' => '默认10分钟，减少数据库压力。',
  ),
  5 => array (
    'name' => 'player_remarks',
    'title' => '播放器线路备注',
    'type' => 'textarea',
    'value' => '',
    'tip' => '每行填写一个播放器标识=备注，例如 hnm3u8=高清线路；留空则显示默认线路名称。',
  ),
  6 => array (
    'name' => 'splash_image',
    'title' => 'APP开屏图片地址',
    'type' => 'text',
    'value' => '',
    'tip' => '填写可公开访问的图片URL；留空使用APP内置默认启动画面。',
  ),
  7 => array (
    'name' => 'splash_duration',
    'title' => '开屏最短展示时间（毫秒）',
    'type' => 'number',
    'value' => 2200,
    'tip' => '建议2000-4000毫秒；后台请求未完成时会继续停留，避免空白首页。',
  ),
);
