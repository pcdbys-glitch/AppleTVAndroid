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

        // Automatically scan enabled videos for their actual player source identifiers.
        $playerSources = array();
        try {
            $sourceRows = Db::name('vod')->where('vod_status', 1)->where('vod_play_from', '<>', '')->field('vod_play_from')->group('vod_play_from')->limit(500)->select();
            foreach ($sourceRows ?: array() as $sourceRow) {
                foreach (explode('$
            'cfg' => array_merge(array(
                'recommend_level' => 9, 'slide_limit' => 8, 'category_limit' => 12, 'cache_seconds' => 600,
            ), $cfg),
            'categories' => $tree,
            'selected_ids' => $selectedIds,
            'player_sources' => $playerSources,
            'message' => $message,
            'api_url' => request()->domain() . '/index.php/addons/apptvhome/api/index',
        ));
    }
    public function members()
    {
        $message = '';
        if ($this->request->isPost()) {
            $userId = intval($this->request->post('user_id', 0));
            $groupId = intval($this->request->post('group_id', 2));
            $endInput = trim((string)$this->request->post('user_end_time', ''));
            $user = Db::name('user')->where('user_id', $userId)->find();
            $group = Db::name('group')->where('group_id', $groupId)->where('group_status', 1)->find();
            if (!$user || !$group) {
                $message = '保存失败：用户或会员组不存在，或会员组未启用。';
            } else {
                // datetime-local uses YYYY-MM-DDTHH:mm; also accept the older space-separated format.
                $endTime = $groupId > 2 ? strtotime(str_replace('T', ' ', $endInput)) : 0;
                if ($groupId > 2 && (!$endTime || $endTime <= time())) {
                    $message = 'VIP会员必须设置一个晚于当前时间的到期时间。';
                } else {
                    $saved = Db::name('user')->where('user_id', $userId)->update(array(
                        'group_id' => (string)$groupId,
                        'user_end_time' => intval($endTime),
                    ));
                    $message = $saved === false ? '保存失败，请检查数据库字段和权限。' : '会员资料已保存。';
                }
            }
        }

        $keyword = trim((string)$this->request->get('wd', ''));
        $where = array();
        if ($keyword !== '') $where['user_name'] = array('like', '%' . $keyword . '%');
        $users = Db::name('user')->where($where)
            ->field('user_id,user_name,user_nick_name,group_id,user_end_time,user_status')
            ->order('user_id desc')->limit(100)->select();
        $groups = Db::name('group')->where('group_status', 1)->order('group_id asc')
            ->field('group_id,group_name')->select();
        $groupMap = array();
        foreach ($groups ?: array() as $group) $groupMap[intval($group['group_id'])] = $group['group_name'];
        $users = is_array($users) ? $users : array();
        foreach ($users as &$user) {
            $ids = explode(',', (string)$user['group_id']);
            $names = array();
            $numericIds = array_map('intval', $ids);
            $user['current_group_id'] = empty($numericIds) ? 2 : max($numericIds);
            foreach ($ids as $gid) if (isset($groupMap[intval($gid)])) $names[] = $groupMap[intval($gid)];
            $user['group_name'] = implode('、', $names);
            $user['user_end_time_input'] = intval($user['user_end_time']) > 0 ? date('Y-m-d\\TH:i', intval($user['user_end_time'])) : '';
        }
        unset($user);

        return $this->fetch('admin/members', array(
            'users' => $users ?: array(),
            'groups' => $groups ?: array(),
            'keyword' => $keyword,
            'message' => $message,
        ));
    }
}
, (string)$sourceRow['vod_play_from']) as $source) {
                    $source = trim($source);
                    if ($source !== '' && !in_array($source, $playerSources, true)) $playerSources[] = $source;
                }
            }
            sort($playerSources);
        } catch (\\Exception $e) {
            \\think\\Log::record('apptvhome player scan: '.$e->getMessage(), 'error');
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
    public function members()
    {
        $message = '';
        if ($this->request->isPost()) {
            $userId = intval($this->request->post('user_id', 0));
            $groupId = intval($this->request->post('group_id', 2));
            $endInput = trim((string)$this->request->post('user_end_time', ''));
            $user = Db::name('user')->where('user_id', $userId)->find();
            $group = Db::name('group')->where('group_id', $groupId)->where('group_status', 1)->find();
            if (!$user || !$group) {
                $message = '保存失败：用户或会员组不存在，或会员组未启用。';
            } else {
                // datetime-local uses YYYY-MM-DDTHH:mm; also accept the older space-separated format.
                $endTime = $groupId > 2 ? strtotime(str_replace('T', ' ', $endInput)) : 0;
                if ($groupId > 2 && (!$endTime || $endTime <= time())) {
                    $message = 'VIP会员必须设置一个晚于当前时间的到期时间。';
                } else {
                    $saved = Db::name('user')->where('user_id', $userId)->update(array(
                        'group_id' => (string)$groupId,
                        'user_end_time' => intval($endTime),
                    ));
                    $message = $saved === false ? '保存失败，请检查数据库字段和权限。' : '会员资料已保存。';
                }
            }
        }

        $keyword = trim((string)$this->request->get('wd', ''));
        $where = array();
        if ($keyword !== '') $where['user_name'] = array('like', '%' . $keyword . '%');
        $users = Db::name('user')->where($where)
            ->field('user_id,user_name,user_nick_name,group_id,user_end_time,user_status')
            ->order('user_id desc')->limit(100)->select();
        $groups = Db::name('group')->where('group_status', 1)->order('group_id asc')
            ->field('group_id,group_name')->select();
        $groupMap = array();
        foreach ($groups ?: array() as $group) $groupMap[intval($group['group_id'])] = $group['group_name'];
        $users = is_array($users) ? $users : array();
        foreach ($users as &$user) {
            $ids = explode(',', (string)$user['group_id']);
            $names = array();
            $numericIds = array_map('intval', $ids);
            $user['current_group_id'] = empty($numericIds) ? 2 : max($numericIds);
            foreach ($ids as $gid) if (isset($groupMap[intval($gid)])) $names[] = $groupMap[intval($gid)];
            $user['group_name'] = implode('、', $names);
            $user['user_end_time_input'] = intval($user['user_end_time']) > 0 ? date('Y-m-d\\TH:i', intval($user['user_end_time'])) : '';
        }
        unset($user);

        return $this->fetch('admin/members', array(
            'users' => $users ?: array(),
            'groups' => $groups ?: array(),
            'keyword' => $keyword,
            'message' => $message,
        ));
    }
}
