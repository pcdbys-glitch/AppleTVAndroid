<?php
namespace addons\apptvhome;

use think\Addons;
use Exception;
use think\Log;

class Apptvhome extends Addons
{
    public function install()
    {
        return true;
    }

    public function uninstall()
    {
        return true;
    }

    public function appInit()
    {
        $uri = isset($_SERVER['REQUEST_URI']) ? $_SERVER['REQUEST_URI'] : '';
        if (strpos($uri, '/addons/apptvhome/') !== false || strpos($uri, 's=/addons/apptvhome/') !== false) {
            \think\App::route(true);
        }

        // AppleCMS' public vod detail API includes raw play/download URLs.
        // Keep catalog/search metadata visible, but remove stream URLs unless
        // the request carries a valid CMS login and the account is authorized.
        $path = parse_url($uri, PHP_URL_PATH);
        $action = isset($_GET['ac']) ? strtolower(trim((string)$_GET['ac'])) : '';
        if (is_string($path) && preg_match('#/api\\.php/provide/vod/?$#i', $path) && $action === 'detail') {
            header('Cache-Control: private, no-store, max-age=0');
            header('Pragma: no-cache');

            $allowed = false;
            try {
                require_once __DIR__ . '/controller/Schema.php';
                \addons\apptvhome\controller\Schema::ensure();
                $userId = intval(cookie('user_id'));
                $userName = htmlspecialchars(urldecode(trim((string)cookie('user_name'))));
                $userCheck = htmlspecialchars(urldecode(trim((string)cookie('user_check'))));
                if ($userId > 0 && $userName !== '' && $userCheck !== '') {
                    $user = \think\Db::name('user')->where(array(
                        'user_id'=>$userId, 'user_name'=>$userName, 'user_status'=>1
                    ))->find();
                    if ($user) {
                        $expected = md5((string)$user['user_random'].'-'.(string)$user['user_name'].'-'.intval($user['user_id']).'-');
                        $deviceKey = trim((string)request()->header('X-Device-Key'));
                        $sessionToken = trim((string)request()->header('X-App-Session'));
                        $appSessionValid = true;
                        // Requests marked as APP traffic must pass the same server-side
                        // session check as protected plugin APIs. Browser CMS sessions
                        // without APP headers retain the site's normal playback behavior.
                        if ($deviceKey !== '' || $sessionToken !== '') {
                            $appSessionValid = false;
                            if ($deviceKey !== '' && $sessionToken !== '') {
                                $session = \think\Db::name('apptvhome_session')->where(array(
                                    'user_id'=>$userId,
                                    'token_hash'=>hash('sha256',$sessionToken),
                                    'status'=>1
                                ))->find();
                                $appSessionValid = false;
                                if ($session) {
                                    $sessionCreated = intval($session['created_at']);
                                    $sessionLastSeen = intval($session['last_seen']);
                                    if ($sessionCreated >= time()-90*86400 && $sessionLastSeen >= time()-30*86400) {
                                        $appSessionValid = true;
                                        if ($sessionLastSeen < time()-60) {
                                            \think\Db::name('apptvhome_session')
                                                ->where('id',intval($session['id']))
                                                ->update(array('last_seen'=>time()));
                                        }
                                    } else {
                                        \think\Db::name('apptvhome_session')
                                            ->where('id',intval($session['id']))
                                            ->update(array('status'=>0));
                                    }
                                }
                            }
                        }
                        if (hash_equals($expected, $userCheck) && $appSessionValid) {
                            $member = \think\Db::name('apptvhome_member')->where('user_id', $userId)->find();
                            $vipEnd = $member && isset($member['vip_expires_at']) ? intval($member['vip_expires_at']) : 0;
                            $experienceEnd = $member && isset($member['experience_expires_at']) ? intval($member['experience_expires_at']) : 0;
                            // Backward compatibility for accounts created before independent expiry fields.
                            if ($vipEnd <= 0 && $experienceEnd <= 0) {
                                $legacyEnd = isset($user['user_end_time']) ? intval($user['user_end_time']) : 0;
                                $legacyType = $member && isset($member['member_type']) ? (string)$member['member_type'] : 'vip';
                                if ($legacyType === 'experience') $experienceEnd = $legacyEnd;
                                else $vipEnd = $legacyEnd;
                            }
                            $isVip = $vipEnd > time();
                            $isExperience = !$isVip && $experienceEnd > time();
                            $cfg = get_addon_config('apptvhome');
                            if (!is_array($cfg)) $cfg = array();
                            if ($isVip) $allowed = true;
                            elseif ($isExperience) $allowed = isset($cfg['allow_experience_play']) && intval($cfg['allow_experience_play']) === 1;
                            else $allowed = isset($cfg['allow_nonmember_play']) && intval($cfg['allow_nonmember_play']) === 1;
                        }
                    }
                }
            } catch (Exception $e) {
                Log::record('apptvhome vod API authorization: '.$e->getMessage(), 'error');
                $allowed = false;
            }

            if (!$allowed) {
                ob_start(function ($output) {
                    $payload = json_decode($output, true);
                    if (!is_array($payload) || !isset($payload['list']) || !is_array($payload['list'])) {
                        return json_encode(array('code'=>0, 'msg'=>'请先登录或确认播放权限。', 'list'=>array()), JSON_UNESCAPED_UNICODE);
                    }
                    foreach ($payload['list'] as &$vod) {
                        if (is_array($vod)) {
                            unset($vod['vod_play_url'], $vod['vod_down_url']);
                        }
                    }
                    unset($vod);
                    return json_encode($payload, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
                });
            }
        }
    }
}
