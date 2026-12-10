<?php
namespace addons\apptvhome\controller;

use think\addons\Controller;
use think\Db;

class Admin extends Controller
{
    protected function _initialize()
    {
        parent::_initialize();
        // 插件路由从 index.php 进入，不一定经过后台登录入口，必须单独验证管理员会话。
        if (session('admin_auth') !== '1' || empty(session('admin_info'))) {
            if (!headers_sent()) {
                http_response_code(403);
                header('Content-Type: text/plain; charset=utf-8');
                header('Cache-Control: no-store');
            }
            exit('请先登录 AppleCMS 后台，再访问首页配置页面。');
        }
    }

    public function index()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();

        $message = '';
        if ($this->request->isPost()) {
            $level = max(0, min(99, intval($this->request->post('recommend_level', 9))));
            $slideLimit = max(1, min(30, intval($this->request->post('slide_limit', 8))));
            $categoryLimit = max(1, min(50, intval($this->request->post('category_limit', 12))));
            $cacheSeconds = max(0, min(86400, intval($this->request->post('cache_seconds', 600))));
            $selected = $this->request->post('category_ids/a', array());
            $ids = array();
            foreach ($selected as $id) {
                $id = intval($id);
                if ($id > 0) $ids[] = $id;
            }
            $newValues = array(
                'recommend_level' => $level,
                'slide_limit' => $slideLimit,
                'category_limit' => $categoryLimit,
                'category_ids' => implode(',', array_unique($ids)),
                'cache_seconds' => $cacheSeconds,
                'player_remarks' => trim((string)$this->request->post('player_remarks', '')),
            );

            // 保留 config.php 中每个字段的标题、类型和说明，仅更新 value。
            $schema = include ADDON_PATH . 'apptvhome' . DS . 'config.php';
            foreach ($schema as &$item) {
                if (isset($newValues[$item['name']])) $item['value'] = $newValues[$item['name']];
            }
            unset($item);
            if (function_exists('set_addon_fullconfig') && set_addon_fullconfig('apptvhome', $schema)) {
                $cfg = $newValues;
                $message = '保存成功。新配置已生效；接口缓存将在下一次请求时按新配置重新生成。';
            } else {
                $message = '保存失败：当前 AppleCMS 插件框架未能写入配置，请检查 addons 目录写入权限。';
            }
        }

        $categories = array();
        try {
            $categories = Db::name('type')->where('type_status', 1)->order('type_sort asc,type_id asc')->field('type_id,type_pid,type_name')->select();
            $categories = is_array($categories) ? $categories : array();
        } catch (\Exception $e) {
            \think\Log::record('apptvhome admin categories: '.$e->getMessage(), 'error');
        }

        $selectedIds = array();
        $raw = isset($cfg['category_ids']) ? trim((string)$cfg['category_ids']) : '';
        if ($raw !== '') {
            foreach (preg_split('/[^0-9]+/', $raw) as $id) {
                $id = intval($id);
                if ($id > 0) $selectedIds[] = $id;
            }
        }

        $tree = array();
        foreach ($categories as $cat) {
            if (intval($cat['type_pid']) === 0) {
                $cat['checked'] = empty($selectedIds) || in_array(intval($cat['type_id']), $selectedIds);
                $tree[] = $cat;
            }
        }

        return $this->fetch('admin/index', array(
            'cfg' => array_merge(array(
                'recommend_level' => 9, 'slide_limit' => 8, 'category_limit' => 12, 'cache_seconds' => 600,
            ), $cfg),
            'categories' => $tree,
            'selected_ids' => $selectedIds,
            'message' => $message,
            'api_url' => request()->domain() . '/index.php/addons/apptvhome/api/index',
        ));
    }
}
