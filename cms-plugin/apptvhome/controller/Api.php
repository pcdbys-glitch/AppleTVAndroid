<?php
namespace addons\apptvhome\controller;

use think\addons\Controller;
use think\Db;
use think\Cache;

class Api extends Controller
{
    public function index()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $level = isset($cfg['recommend_level']) ? max(0, min(99, intval($cfg['recommend_level']))) : 9;
        $slideLimit = isset($cfg['slide_limit']) ? max(1, min(30, intval($cfg['slide_limit']))) : 8;
        $categoryLimit = isset($cfg['category_limit']) ? max(1, min(50, intval($cfg['category_limit']))) : 12;
        $cacheSeconds = isset($cfg['cache_seconds']) ? max(0, min(86400, intval($cfg['cache_seconds']))) : 600;
        // Automatically collect player identifiers from enabled video records.
        $playerRemarks = array();
        try {
            $sourceRows = Db::name('vod')->where('vod_status', 1)->where('vod_play_from', '<>', '')->field('vod_play_from')->group('vod_play_from')->limit(500)->select();
            foreach ($sourceRows ?: array() as $sourceRow) {
                foreach (explode('$$$', (string)$sourceRow['vod_play_from']) as $source) {
                    $source = trim($source);
                    if ($source !== '' && !isset($playerRemarks[$source])) $playerRemarks[$source] = $source;
                }
            }
            ksort($playerRemarks);
        } catch (\Exception $e) {
            \think\Log::record('apptvhome api player scan: '.$e->getMessage(), 'error');
        }
        $cacheKey = 'apptvhome_v2_' . md5(json_encode(array($level, $slideLimit, $categoryLimit, isset($cfg['category_ids']) ? $cfg['category_ids'] : '', $playerRemarks)));

        if ($cacheSeconds > 0) {
            $cached = Cache::get($cacheKey);
            if (is_array($cached)) return json($cached);
        }

        try {
            $categoryQuery = Db::name('type')->where('type_status', 1)->order('type_sort asc,type_id asc');
            $allCategories = $categoryQuery->field('type_id,type_pid,type_name')->select();
            $allCategories = is_array($allCategories) ? $allCategories : array();

            $allowedIds = array();
            $rawIds = isset($cfg['category_ids']) ? trim((string)$cfg['category_ids']) : '';
            if ($rawIds !== '') {
                foreach (preg_split('/[^0-9]+/', $rawIds) as $id) {
                    $id = intval($id);
                    if ($id > 0) $allowedIds[] = $id;
                }
                $allowedIds = array_unique($allowedIds);
            }

            $roots = array();
            $visibleIds = array();
            foreach ($allCategories as $cat) {
                if (intval($cat['type_pid']) === 0 && (empty($allowedIds) || in_array(intval($cat['type_id']), $allowedIds, true))) {
                    $roots[] = $cat;
                    $visibleIds[intval($cat['type_id'])] = true;
                }
            }
            // Keep descendants of the selected root categories so APP category pages
            // can still discover their complete subcategory tree.
            $changed = true;
            while ($changed) {
                $changed = false;
                foreach ($allCategories as $cat) {
                    $parentId = intval($cat['type_pid']);
                    $id = intval($cat['type_id']);
                    if ($parentId > 0 && isset($visibleIds[$parentId]) && !isset($visibleIds[$id])) {
                        $visibleIds[$id] = true;
                        $changed = true;
                    }
                }
            }
            $visibleCategories = array();
            foreach ($allCategories as $cat) {
                if (isset($visibleIds[intval($cat['type_id'])])) $visibleCategories[] = $cat;
            }

            $featuredRows = Db::name('vod')
                ->where('vod_status', 1)
                ->where('vod_level', $level)
                ->order('vod_time desc,vod_id desc')
                ->limit($slideLimit)
                ->field('vod_id,type_id,vod_name,vod_pic,vod_pic_slide,vod_remarks,vod_blurb,vod_content,vod_year,vod_area,vod_score')
                ->select();
            $featured = array();
            foreach ($featuredRows ?: array() as $row) {
                if (empty($row['vod_pic_slide'])) $row['vod_pic_slide'] = isset($row['vod_pic']) ? $row['vod_pic'] : '';
                $featured[] = $row;
            }

            $payload = array(
                'code' => 1,
                'msg' => 'ok',
                'generated_at' => time(),
                'config' => array(
                    'recommend_level' => $level,
                    'slide_limit' => $slideLimit,
                    'category_limit' => $categoryLimit,
                    'cache_seconds' => $cacheSeconds,
                ),
                'categories' => array_values($roots),
                'all_categories' => array_values($visibleCategories),
                'featured' => $featured,
                'player_remarks' => $playerRemarks,
                'player_sources' => array_keys($playerRemarks),
                'player_sources' => array_keys($playerRemarks),
            );
            if ($cacheSeconds > 0) Cache::set($cacheKey, $payload, $cacheSeconds);
            return json($payload);
        } catch (\Exception $e) {
            \think\Log::record('apptvhome api: ' . $e->getMessage(), 'error');
            return json(array('code' => 0, 'msg' => '首页数据暂时不可用'));
        }
    }
    public function member()
    {
        $check = model('User')->checkLogin();
        if (!is_array($check) || intval($check['code']) !== 1) {
            return json(array('code' => 1401, 'msg' => '请先登录网站会员账号。'));
        }
        $info = $check['info'];
        $groupIds = array_map('intval', explode(',', (string)(isset($info['group_id']) ? $info['group_id'] : '1')));
        $groupId = empty($groupIds) ? 1 : max($groupIds);
        $endTime = isset($info['user_end_time']) ? intval($info['user_end_time']) : 0;
        $groupName = isset($info['group']['group_name']) ? $info['group']['group_name'] : '普通用户';
        $isVip = $groupId > 2 && $endTime > time();
        return json(array(
            'code' => 1,
            'msg' => 'ok',
            'data' => array(
                'is_login' => true,
                'is_vip' => $isVip,
                'user_id' => intval($info['user_id']),
                'user_name' => (string)$info['user_name'],
                'group_id' => $groupId,
                'group_name' => (string)$groupName,
                'expires_at' => $endTime,
            ),
        ));
    }
}
