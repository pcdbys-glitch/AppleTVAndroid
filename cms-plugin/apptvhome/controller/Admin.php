<?php
namespace addons\apptvhome\controller;
use think\addons\Controller;
use think\Db;
use think\Cache;

require_once __DIR__ . '/Schema.php';
require_once __DIR__ . '/UpdateSecurity.php';
require_once __DIR__ . '/MailTemplate.php';

class Admin extends Controller
{
    protected function _initialize()
    {
        parent::_initialize();
        if (session('admin_auth') !== '1' || empty(session('admin_info'))) {
            if (!headers_sent()) { http_response_code(403); header('Content-Type: text/plain; charset=utf-8'); header('Cache-Control: no-store'); }
            exit('请先登录 AppleCMS 后台，再访问 AppleTV 管理页面。');
        }
        $csrfToken = session('apptvhome_admin_csrf');
        if (!is_string($csrfToken) || strlen($csrfToken) !== 64) {
            try { $csrfToken = bin2hex(random_bytes(32)); }
            catch (\Exception $e) {
                if (!headers_sent()) { http_response_code(503); header('Cache-Control: no-store'); }
                exit('无法初始化后台安全令牌，请刷新页面后重试。');
            }
            session('apptvhome_admin_csrf', $csrfToken);
        }
        if ($this->request->isPost()) {
            $submittedToken = trim((string)$this->request->post('_csrf', ''));
            if ($submittedToken === '' || !hash_equals($csrfToken, $submittedToken)) {
                if (!headers_sent()) {
                    http_response_code(419);
                    header('Content-Type: text/plain; charset=utf-8');
                    header('Cache-Control: no-store');
                }
                exit('后台安全校验失败，请刷新页面后重试。');
            }
        }
        $this->assign('admin_csrf', $csrfToken);
        Schema::ensure();
    }

    public function index()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $message = '';
        if ($this->request->isPost()) {
            $selected = $this->request->post('category_ids/a', array());
            $ids = array();
            foreach ($selected as $id) { $id = intval($id); if ($id > 0) $ids[] = $id; }
            $values = array(
                'recommend_level' => max(0, min(99, intval($this->request->post('recommend_level', 9)))),
                'slide_limit' => max(1, min(30, intval($this->request->post('slide_limit', 8)))),
                'category_limit' => max(1, min(50, intval($this->request->post('category_limit', 12)))),
                'category_ids' => implode(',', array_unique($ids)),
                'cache_seconds' => max(0, min(86400, intval($this->request->post('cache_seconds', 600)))),
                'player_remarks' => trim((string)$this->request->post('player_remarks', '')),
                'splash_image' => trim((string)$this->request->post('splash_image', isset($cfg['splash_image']) ? $cfg['splash_image'] : '')),
                'splash_duration' => max(1000, min(10000, intval($this->request->post('splash_duration', 2200)))),
                'contact_email' => (filter_var(trim((string)$this->request->post('contact_email', isset($cfg['contact_email']) ? $cfg['contact_email'] : '')), FILTER_VALIDATE_EMAIL) ? trim((string)$this->request->post('contact_email', isset($cfg['contact_email']) ? $cfg['contact_email'] : '')) : ''),
                'contact_email_enabled' => intval($this->request->post('contact_email_enabled', 0)) === 1 ? 1 : 0,
                'vip_avatar_enabled' => intval($this->request->post('vip_avatar_enabled', 0)) === 1 ? 1 : 0,
            );
            $schema = include ADDON_PATH . 'apptvhome' . DS . 'config.php';
            foreach ($schema as &$item) {
                if (!isset($item['name'])) continue;
                $name = $item['name'];
                if (array_key_exists($name,$values)) $item['value'] = $values[$name];
                elseif (array_key_exists($name,$cfg)) $item['value'] = $cfg[$name];
            }
            unset($item);
            if (function_exists('set_addon_fullconfig') && set_addon_fullconfig('apptvhome', $schema)) {
                $cfg = array_merge($cfg, $values); $message = '首页配置保存成功。';
            } else $message = '保存失败，请检查 addons 目录写入权限。';
        }

        $stats = array('users'=>0,'vip'=>0,'cards'=>0,'devices'=>0,'notices'=>0);
        try {
            $stats['users'] = intval(Db::name('user')->count());
            $stats['vip'] = intval(Db::name('user')->where('user_end_time','>',time())->where('group_id','>',2)->count());
            $stats['cards'] = intval(Db::name('apptvhome_card')->count());
            $stats['devices'] = intval(Db::name('apptvhome_device')->where('status',1)->count());
            $stats['notices'] = intval(Db::name('apptvhome_notice')->where('status',1)->count());
        } catch (\Exception $e) { \think\Log::record('apptvhome dashboard stats: '.$e->getMessage(), 'error'); }

        $categories = array();
        try { $categories = Db::name('type')->where('type_status', 1)->order('type_sort asc,type_id asc')->field('type_id,type_pid,type_name')->select(); }
        catch (\Exception $e) { \think\Log::record('apptvhome categories: '.$e->getMessage(), 'error'); }
        if (!is_array($categories)) $categories = array();
        $selectedIds = array();
        $raw = isset($cfg['category_ids']) ? trim((string)$cfg['category_ids']) : '';
        if ($raw !== '') foreach (preg_split('/[^0-9]+/', $raw) as $id) { $id = intval($id); if ($id > 0) $selectedIds[] = $id; }
        $tree = array();
        foreach ($categories as $cat) if (intval($cat['type_pid']) === 0) { $cat['checked'] = empty($selectedIds) || in_array(intval($cat['type_id']), $selectedIds); $tree[] = $cat; }

        $playerSources = array();
        try {
            $rows = Db::name('vod')->where('vod_status', 1)->where('vod_play_from', '<>', '')->field('vod_play_from')->group('vod_play_from')->limit(500)->select();
            foreach ($rows ?: array() as $row) foreach (explode('$$$', (string)$row['vod_play_from']) as $source) {
                $source = trim($source); if ($source !== '' && !in_array($source, $playerSources, true)) $playerSources[] = $source;
            }
            sort($playerSources);
        } catch (\Exception $e) { \think\Log::record('apptvhome player scan: '.$e->getMessage(), 'error'); }

        $updateRelease = $this->latestGithubRelease();
        $currentPluginVersion = $this->currentPluginVersion();
        $latestPluginVersion = $updateRelease ? ltrim((string)$updateRelease['tag_name'],'vV') : '';
        return $this->fetch('admin/index', array(
            'cfg' => array_merge(array('recommend_level'=>9,'slide_limit'=>8,'category_limit'=>12,'cache_seconds'=>600,'splash_duration'=>2200,'splash_image'=>'','contact_email'=>'','contact_email_enabled'=>1,'vip_avatar_enabled'=>1), $cfg),
            'categories' => $tree, 'selected_ids' => $selectedIds, 'player_sources' => $playerSources,
            'message' => $message, 'api_url' => request()->domain().'/index.php/addons/apptvhome/api/index', 'stats' => $stats,
            'current_plugin_version'=>$currentPluginVersion, 'latest_plugin_version'=>$latestPluginVersion,
            'plugin_update_available'=>$latestPluginVersion !== '' && version_compare($latestPluginVersion,$currentPluginVersion,'>')
        ));
    }


    public function ads()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $message = '';
        if ($this->request->isPost()) {
            $types = array('image','video');
            $readExpiry = function($name) use ($cfg) {
                $raw = trim((string)$this->request->post($name, ''));
                if ($raw === '') return 0;
                $parsed = strtotime(str_replace('T', ' ', $raw));
                return $parsed !== false ? $parsed : (isset($cfg[$name]) ? max(0, intval($cfg[$name])) : 0);
            };
            $values = array(
                'splash_ad_expires_at'=>$readExpiry('splash_ad_expires_at'),
                'popup_ad_expires_at'=>$readExpiry('popup_ad_expires_at'),
                'preroll_expires_at'=>$readExpiry('preroll_expires_at'),
                'pause_ad_expires_at'=>$readExpiry('pause_ad_expires_at'),
                'home_banner_expires_at'=>$readExpiry('home_banner_expires_at'),
                'home_feed_expires_at'=>$readExpiry('home_feed_expires_at'),
                'detail_banner_expires_at'=>$readExpiry('detail_banner_expires_at'),
                'splash_ad_enabled'=>intval($this->request->post('splash_ad_enabled',0))===1?1:0,
                'splash_media_type'=>in_array($this->request->post('splash_media_type','image'),$types,true)?$this->request->post('splash_media_type','image'):'image',
                'splash_image'=>trim((string)$this->request->post('splash_image',isset($cfg['splash_image'])?$cfg['splash_image']:'')),
                'splash_video'=>trim((string)$this->request->post('splash_video','')),
                'splash_duration'=>max(1000,min(30000,intval($this->request->post('splash_duration',2200)))),
                'splash_skip_enabled'=>intval($this->request->post('splash_skip_enabled',0))===1?1:0,
                'splash_skip_after'=>max(0,min(30,intval($this->request->post('splash_skip_after',5)))),
                'splash_click_url'=>trim((string)$this->request->post('splash_click_url','')),
                'ad_vip_free'=>intval($this->request->post('ad_vip_free',0))===1?1:0,
                'ad_svip_free'=>intval($this->request->post('ad_svip_free',1))===1?1:0,
                'splash_vip_free'=>intval($this->request->post('splash_vip_free',0))===1?1:0,
                'preroll_enabled'=>intval($this->request->post('preroll_enabled',0))===1?1:0,
                'preroll_media_type'=>in_array($this->request->post('preroll_media_type','video'),$types,true)?$this->request->post('preroll_media_type','video'):'video',
                'preroll_media_url'=>trim((string)$this->request->post('preroll_media_url','')),
                'preroll_click_url'=>trim((string)$this->request->post('preroll_click_url','')),
                'preroll_duration'=>max(1,min(300,intval($this->request->post('preroll_duration',15)))),
                'preroll_skip_enabled'=>intval($this->request->post('preroll_skip_enabled',1))===1?1:0,
                'preroll_skip_after'=>max(0,min(120,intval($this->request->post('preroll_skip_after',5)))),
                'preroll_vip_free'=>intval($this->request->post('preroll_vip_free',0))===1?1:0,
                'preroll_each_episode'=>intval($this->request->post('preroll_each_episode',0))===1?1:0,
                'pause_ad_enabled'=>intval($this->request->post('pause_ad_enabled',0))===1?1:0,
                'pause_ad_media_type'=>in_array($this->request->post('pause_ad_media_type','image'),$types,true)?$this->request->post('pause_ad_media_type','image'):'image',
                'pause_ad_media_url'=>trim((string)$this->request->post('pause_ad_media_url','')),
                'pause_ad_delay'=>max(0,min(600,intval($this->request->post('pause_ad_delay',5)))),
                'pause_ad_link'=>trim((string)$this->request->post('pause_ad_link','')),
                'pause_ad_vip_free'=>intval($this->request->post('pause_ad_vip_free',0))===1?1:0,
                'pause_ad_frequency'=>max(0,min(60,intval($this->request->post('pause_ad_frequency',1)))),
                'popup_ad_enabled'=>intval($this->request->post('popup_ad_enabled',0))===1?1:0,
                'popup_ad_image'=>trim((string)$this->request->post('popup_ad_image','')),
                'popup_ad_click_url'=>trim((string)$this->request->post('popup_ad_click_url','')),
                'popup_ad_pages'=>in_array($this->request->post('popup_ad_pages','both'),array('home','category','both'),true)?$this->request->post('popup_ad_pages','both'):'both',
                'popup_ad_delay'=>max(0,min(60,intval($this->request->post('popup_ad_delay',3)))),
                'popup_ad_daily_limit'=>max(0,min(100,intval($this->request->post('popup_ad_daily_limit',2)))),
                'popup_ad_cooldown_hours'=>max(0,min(168,intval($this->request->post('popup_ad_cooldown_hours',12)))),
                'popup_ad_vip_free'=>intval($this->request->post('popup_ad_vip_free',1))===1?1:0,
                'home_banner_enabled'=>intval($this->request->post('home_banner_enabled',0))===1?1:0,
                'home_banner_image'=>trim((string)$this->request->post('home_banner_image','')),
                'home_banner_link'=>trim((string)$this->request->post('home_banner_link','')),
                'home_banner_vip_free'=>intval($this->request->post('home_banner_vip_free',0))===1?1:0,
                'home_feed_enabled'=>intval($this->request->post('home_feed_enabled',0))===1?1:0,
                'home_feed_image'=>trim((string)$this->request->post('home_feed_image','')),
                'home_feed_link'=>trim((string)$this->request->post('home_feed_link','')),
                'home_feed_vip_free'=>intval($this->request->post('home_feed_vip_free',0))===1?1:0,
                'feed_mode'=>$this->request->post('feed_mode','random')==='fixed'?'fixed':'random',
                'feed_start'=>max(1,intval($this->request->post('feed_start',8))),
                'feed_interval'=>max(1,intval($this->request->post('feed_interval',12))),
                'feed_max'=>max(0,intval($this->request->post('feed_max',2))),
                'feed_home'=>intval($this->request->post('feed_home',0))===1?1:0,
                'feed_category'=>intval($this->request->post('feed_category',0))===1?1:0,
                'feed_search'=>intval($this->request->post('feed_search',0))===1?1:0,
                'detail_banner_enabled'=>intval($this->request->post('detail_banner_enabled',0))===1?1:0,
                'detail_banner_image'=>trim((string)$this->request->post('detail_banner_image','')),
                'detail_banner_link'=>trim((string)$this->request->post('detail_banner_link','')),
                'detail_banner_vip_free'=>intval($this->request->post('detail_banner_vip_free',0))===1?1:0,
            );
            $schema=include ADDON_PATH.'apptvhome'.DS.'config.php';
            foreach($schema as &$item) {
                if (!isset($item['name'])) continue;
                $name = $item['name'];
                if (array_key_exists($name,$values)) $item['value'] = $values[$name];
                elseif (array_key_exists($name,$cfg)) $item['value'] = $cfg[$name];
            }
            unset($item);
            if(function_exists('set_addon_fullconfig') && set_addon_fullconfig('apptvhome',$schema)) {
                $cfg=array_merge($cfg,$values); $message='广告配置已保存；APP 下次拉取配置时生效。';
            } else $message='保存失败，请检查 addons 目录写入权限。';
        }
        $defaults=array(
            'splash_ad_expires_at'=>0,'popup_ad_expires_at'=>0,'preroll_expires_at'=>0,
            'pause_ad_expires_at'=>0,'home_banner_expires_at'=>0,'home_feed_expires_at'=>0,'detail_banner_expires_at'=>0,
            'splash_ad_enabled'=>0,'splash_media_type'=>'image','splash_image'=>'','splash_video'=>'','splash_duration'=>2200,
            'ad_vip_free'=>0,'ad_svip_free'=>1,
            'splash_skip_enabled'=>1,'splash_skip_after'=>5,'splash_click_url'=>'','splash_vip_free'=>0,
            'preroll_enabled'=>0,'preroll_media_type'=>'video','preroll_media_url'=>'','preroll_click_url'=>'','preroll_duration'=>15,
            'preroll_skip_enabled'=>1,'preroll_skip_after'=>5,'preroll_vip_free'=>0,'preroll_each_episode'=>0,
            'pause_ad_enabled'=>0,'pause_ad_media_type'=>'image','pause_ad_media_url'=>'','pause_ad_delay'=>5,
            'pause_ad_link'=>'','pause_ad_vip_free'=>0,'pause_ad_frequency'=>1,
            'popup_ad_enabled'=>0,'popup_ad_image'=>'','popup_ad_click_url'=>'','popup_ad_pages'=>'both',
            'popup_ad_delay'=>3,'popup_ad_daily_limit'=>2,'popup_ad_cooldown_hours'=>12,'popup_ad_vip_free'=>1,
            'home_banner_enabled'=>0,'home_banner_image'=>'','home_banner_link'=>'','home_banner_vip_free'=>0,
            'feed_mode'=>'random','feed_start'=>8,'feed_interval'=>12,'feed_max'=>2,'feed_home'=>1,'feed_category'=>1,'feed_search'=>1,'home_feed_enabled'=>0,'home_feed_image'=>'','home_feed_link'=>'','home_feed_vip_free'=>0,
            'detail_banner_enabled'=>0,'detail_banner_image'=>'','detail_banner_link'=>'','detail_banner_vip_free'=>0
        );
        $this->restoreAdMedia($cfg);
        $viewCfg = array_merge($defaults,$cfg);
        foreach (array('splash_ad_expires_at','popup_ad_expires_at','preroll_expires_at','pause_ad_expires_at','home_banner_expires_at','home_feed_expires_at','detail_banner_expires_at') as $expiryKey) {
            $expiryValue = max(0, intval($viewCfg[$expiryKey]));
            $viewCfg[$expiryKey . '_input'] = $expiryValue > 0 ? date('Y-m-d\\TH:i', $expiryValue) : '';
        }
        return $this->fetch('admin/ads',array('cfg'=>$viewCfg,'message'=>$message));
    }

    private function adMediaDirectory()
    {
        $root = rtrim(ROOT_PATH, '/\\');
        $public = $root . DIRECTORY_SEPARATOR . 'public';
        $doc = isset($_SERVER['DOCUMENT_ROOT']) ? realpath($_SERVER['DOCUMENT_ROOT']) : false;
        $base = ($doc && realpath($public) === $doc) || (!is_file($root . '/index.php') && is_file($public . '/index.php')) ? $public : $root;
        return $base . DIRECTORY_SEPARATOR . 'uploads' . DIRECTORY_SEPARATOR . 'apptv_ads';
    }

    private function restoreAdMedia($cfg)
    {
        $dest = $this->adMediaDirectory();
        $old = rtrim(ROOT_PATH, '/\\') . '/public/uploads/apptv_ads';
        if (realpath($dest) === realpath($old)) return;
        foreach (array('splash_image','splash_video','popup_ad_image','preroll_media_url','pause_ad_media_url','home_banner_image','home_feed_image','detail_banner_image') as $key) {
            $url = isset($cfg[$key]) ? (string)$cfg[$key] : '';
            if (!preg_match('~/uploads/apptv_ads/([a-f0-9]{40}\\.(?:jpg|png|webp|gif|mp4|webm))(?:[?#].*)?$~i', $url, $m)) continue;
            $src = $old . '/' . $m[1];
            $target = $dest . '/' . $m[1];
            if (!is_file($src) || is_file($target)) continue;
            if (!is_dir($dest) && !@mkdir($dest, 0755, true) && !is_dir($dest)) continue;
            @copy($src, $target);
        }
    }

    public function uploadAdMedia()
    {
        $fail = function($message) { return json(array('error'=>$message), 400); };
        if (!$this->request->isPost()) return $fail('请求方式无效');
        $slot = (string)$this->request->post('slot', '');
        $slots = array('splash_image'=>'image','splash_video'=>'video','popup_ad_image'=>'image','preroll_media_url'=>'both','pause_ad_media_url'=>'both','home_banner_image'=>'image','home_feed_image'=>'image','detail_banner_image'=>'image');
        if (!isset($slots[$slot])) return $fail('广告位无效');
        $f = isset($_FILES['media']) ? $_FILES['media'] : array();
        if (!isset($f['error']) || $f['error'] !== UPLOAD_ERR_OK || !isset($f['size'], $f['tmp_name']) || !is_uploaded_file($f['tmp_name'])) return $fail('上传失败，请检查服务器上传大小限制');
        $size = intval($f['size']);
        if ($size < 1 || $size > 30 * 1024 * 1024) return $fail('文件最大允许 30 MB');
        $images = array('image/jpeg'=>'jpg','image/png'=>'png','image/webp'=>'webp','image/gif'=>'gif');
        $videos = array('video/mp4'=>'mp4','video/webm'=>'webm');
        $ext = null;
        if ($slots[$slot] !== 'video') {
            $info = @getimagesize($f['tmp_name']);
            if ($info && isset($images[$info['mime']])) $ext = $images[$info['mime']];
        }
        if ($ext === null && $slots[$slot] !== 'image') {
            $mime = function_exists('finfo_open') ? @finfo_open(FILEINFO_MIME_TYPE) : false;
            $type = $mime ? finfo_file($mime, $f['tmp_name']) : '';
            if ($mime) finfo_close($mime);
            if (isset($videos[$type])) $ext = $videos[$type];
            elseif ($type === 'application/octet-stream' && strtolower(pathinfo(isset($f['name']) ? $f['name'] : '', PATHINFO_EXTENSION)) === 'mp4') {
                $head = file_get_contents($f['tmp_name'], false, null, 0, 12);
                if (strlen($head) >= 12 && substr($head, 4, 4) === 'ftyp') $ext = 'mp4';
            }
        }
        if ($ext === null) return $fail('文件格式无效，请上传 JPG、PNG、WebP、GIF、MP4 或 WebM');
        $dir = $this->adMediaDirectory();
        if (!is_dir($dir) && !@mkdir($dir, 0755, true) && !is_dir($dir)) return $fail('无法创建广告上传目录');
        try { $name = bin2hex(random_bytes(20)) . '.' . $ext; }
        catch (\Exception $e) { return $fail('无法生成文件名'); }
        if (!move_uploaded_file($f['tmp_name'], $dir . DIRECTORY_SEPARATOR . $name)) return $fail('保存失败，请检查 uploads 目录权限');
        return json(array('url'=>$this->request->domain() . '/uploads/apptv_ads/' . $name));
    }

    private function latestGithubRelease()
    {
        // Plugin updater follows the newest plugin-bearing release, never the global APP release tag.
        // APP-only releases must not advance the CMS plugin version. Select the
        // newest published release that actually contains a plugin package.
        $cached = Cache::get('apptvhome_latest_plugin_release_v2');
        if (is_array($cached) && !empty($cached['tag_name']) && !empty($cached['assets'])) return $cached;
        $url = 'https://api.github.com/repos/pcdbys-glitch/AppleTVAndroid/releases?per_page=50';
        $raw = false;
        if (function_exists('curl_init')) {
            $ch = curl_init($url);
            curl_setopt_array($ch, array(CURLOPT_RETURNTRANSFER=>true,CURLOPT_FOLLOWLOCATION=>true,
                CURLOPT_CONNECTTIMEOUT=>6,CURLOPT_TIMEOUT=>15,
                CURLOPT_HTTPHEADER=>array('Accept: application/vnd.github+json','User-Agent: YSMao-CMS-Updater')));
            $raw = curl_exec($ch);
            $status = intval(curl_getinfo($ch, CURLINFO_HTTP_CODE));
            curl_close($ch);
            if ($status < 200 || $status >= 300) $raw = false;
        } else {
            $ctx = stream_context_create(array('http'=>array('timeout'=>15,
                'header'=>"Accept: application/vnd.github+json\r\nUser-Agent: YSMao-CMS-Updater\r\n")));
            $raw = @file_get_contents($url, false, $ctx);
        }
        $releases = is_string($raw) ? json_decode($raw, true) : null;
        if (is_array($releases)) {
            foreach ($releases as $release) {
                if (!is_array($release) || empty($release['tag_name']) || empty($release['assets']) ||
                    !empty($release['draft']) || !empty($release['prerelease'])) continue;
                $hasPlugin = false;
                foreach ($release['assets'] as $asset) {
                    if (isset($asset['name']) && $asset['name'] === 'AppleTV-AppleCMS-Homepage-Plugin.zip') {
                        $hasPlugin = true;
                        break;
                    }
                }
                if ($hasPlugin) {
                    Cache::set('apptvhome_latest_plugin_release_v2',$release,900);
                    return $release;
                }
            }
        }
        return false;
    }

    private function releaseChecksum($release, $assetName)
    {
        $url = '';
        foreach ($release['assets'] as $item) if (!empty($item['name']) && $item['name'] === 'SHA256SUMS.txt') $url = isset($item['browser_download_url']) ? $item['browser_download_url'] : '';
        if ($url === '') return '';
        $body = false;
        if (function_exists('curl_init')) {
            $ch = curl_init($url);
            curl_setopt_array($ch,array(CURLOPT_RETURNTRANSFER=>true,CURLOPT_FOLLOWLOCATION=>true,CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>10,CURLOPT_USERAGENT=>'YSMao-CMS-Updater'));
            $body = curl_exec($ch); $status = intval(curl_getinfo($ch,CURLINFO_HTTP_CODE)); curl_close($ch);
            if ($status < 200 || $status >= 300) $body = false;
        } else {
            $body = @file_get_contents($url,false,stream_context_create(array('http'=>array('timeout'=>10))));
        }
        if (!is_string($body)) return '';
        $pattern = '/^([a-f0-9]{64})\\s+\\*?' . preg_quote($assetName,'/') . '\\s*$/mi';
        return preg_match($pattern,$body,$match) ? strtolower($match[1]) : '';
    }

    private function currentPluginVersion()
    {
        $file = ADDON_PATH . 'apptvhome' . DS . 'version.php';
        if (!is_file($file)) return '1.0.0';
        $version = include $file;
        return is_string($version) ? $version : '1.0.0';
    }

    private function removeUpdateDirectory($dir)
    {
        if (!is_dir($dir)) return;
        $items = scandir($dir);
        foreach ($items as $item) {
            if ($item === '.' || $item === '..') continue;
            $path = $dir . DIRECTORY_SEPARATOR . $item;
            if (is_dir($path) && !is_link($path)) $this->removeUpdateDirectory($path);
            else @unlink($path);
        }
        @rmdir($dir);
    }

    private function appUpdateStorageDirectory()
    {
        // Prefer persistent private backup storage; all candidates must remain outside DOCUMENT_ROOT.
        $documentRoot = isset($_SERVER['DOCUMENT_ROOT']) ? realpath($_SERVER['DOCUMENT_ROOT']) : false;
        $siteKey = substr(hash('sha256', defined('ROOT_PATH') ? ROOT_PATH : ADDON_PATH), 0, 16);
        $directoryName = 'apptvhome_private_updates_' . $siteKey;
        $bases = array('/www/backup');
        if (defined('ROOT_PATH')) $bases[] = dirname(rtrim(ROOT_PATH, '/\\'));
        if (defined('RUNTIME_PATH')) $bases[] = rtrim(RUNTIME_PATH, '/\\');
        if (function_exists('sys_get_temp_dir')) $bases[] = sys_get_temp_dir();
        foreach ($bases as $base) {
            if (!is_string($base) || $base === '') continue;
            if (!is_dir($base) && !@mkdir($base, 0700, true) && !is_dir($base)) continue;
            if (!is_dir($base) || !is_writable($base) || is_link($base)) continue;
            $realBase = realpath($base);
            if (!$realBase) continue;
            if ($documentRoot) {
                $root = rtrim($documentRoot, DIRECTORY_SEPARATOR);
                if ($realBase === $root || strpos($realBase, $root . DIRECTORY_SEPARATOR) === 0) continue;
            }
            $directory = $realBase . DIRECTORY_SEPARATOR . $directoryName;
            if (is_link($directory)) continue;
            if (!is_dir($directory) && !@mkdir($directory, 0700, false)) continue;
            $realDirectory = realpath($directory);
            if (!$realDirectory || !is_dir($realDirectory) || !is_writable($realDirectory) || is_link($directory)) continue;
            if ($documentRoot) {
                $root = rtrim($documentRoot, DIRECTORY_SEPARATOR);
                if ($realDirectory === $root || strpos($realDirectory, $root . DIRECTORY_SEPARATOR) === 0) continue;
            }
            @chmod($realDirectory, 0700);
            return $realDirectory;
        }
        return false;
    }

    private function inspectManagedApk($path, $expectedName, $expectedCode, $previousPath = '')
    {
        $warnings = array();
        if (!function_exists('shell_exec')) {
            return array('metadata'=>array(), 'warning'=>'服务器禁用了 shell_exec，上传端无法调用 Android APK 分析工具；APP 下载后仍会执行 SHA256、包名、版本号和签名校验');
        }
        $analyzer = trim((string)@shell_exec('command -v apkanalyzer 2>/dev/null'));
        $aapt = trim((string)@shell_exec('command -v aapt 2>/dev/null'));
        $metadata = array();
        if ($analyzer !== '') {
            $metadata['package'] = trim((string)@shell_exec(escapeshellarg($analyzer).' manifest application-id '.escapeshellarg($path).' 2>/dev/null'));
            $metadata['versionCode'] = trim((string)@shell_exec(escapeshellarg($analyzer).' manifest version-code '.escapeshellarg($path).' 2>/dev/null'));
            $metadata['versionName'] = trim((string)@shell_exec(escapeshellarg($analyzer).' manifest version-name '.escapeshellarg($path).' 2>/dev/null'));
        } elseif ($aapt !== '') {
            $badging = (string)@shell_exec(escapeshellarg($aapt).' dump badging '.escapeshellarg($path).' 2>/dev/null');
            if (preg_match('/^package: name=\'([^\']+)\' versionCode=\'([^\']+)\' versionName=\'([^\']*)\'/m', $badging, $match)) {
                $metadata = array('package'=>$match[1], 'versionCode'=>$match[2], 'versionName'=>$match[3]);
            }
        }
        if ($metadata) {
            if (isset($metadata['package']) && $metadata['package'] !== 'cc.ysmao.appletv') return array('error'=>'APK 包名不正确：检测到 '.$metadata['package'].'，要求 cc.ysmao.appletv。');
            if (isset($metadata['versionCode']) && intval($metadata['versionCode']) !== intval($expectedCode)) return array('error'=>'APK 内部 versionCode 为 '.$metadata['versionCode'].'，与填写的 '.$expectedCode.' 不一致。');
            if (isset($metadata['versionName']) && $metadata['versionName'] !== '' && $metadata['versionName'] !== (string)$expectedName) return array('error'=>'APK 内部 versionName 为 '.$metadata['versionName'].'，与填写的 '.$expectedName.' 不一致。');
        } else {
            $warnings[] = '服务器未安装 apkanalyzer/aapt，暂时无法在上传端读取 APK 内部版本信息；APP 下载后仍会进行严格校验';
        }

        $apksigner = trim((string)@shell_exec('command -v apksigner 2>/dev/null'));
        if ($apksigner !== '') {
            $output = (string)@shell_exec(escapeshellarg($apksigner).' verify --print-certs '.escapeshellarg($path).' 2>&1');
            if (stripos($output, 'Verifies') === false) return array('error'=>'APK 签名验证失败：'.substr(trim($output),0,240));
            $fingerprint = '';
            if (preg_match('/Signer #1 certificate SHA-256 digest:\s*([a-f0-9]{64})/i', $output, $match)) $fingerprint = strtolower($match[1]);
            if ($fingerprint === '') return array('error'=>'无法从 APK 签名信息中读取 SHA-256 证书指纹。');
            if ($previousPath !== '' && is_file($previousPath)) {
                $oldOutput = (string)@shell_exec(escapeshellarg($apksigner).' verify --print-certs '.escapeshellarg($previousPath).' 2>&1');
                if (preg_match('/Signer #1 certificate SHA-256 digest:\s*([a-f0-9]{64})/i', $oldOutput, $oldMatch)
                    && strtolower($oldMatch[1]) !== $fingerprint) {
                    return array('error'=>'签名证书与当前发布 APK 不一致；为避免用户无法覆盖安装，已拒绝发布。');
                }
            }
            $metadata['signing_sha256'] = $fingerprint;
        } else {
            $warnings[] = '服务器未安装 apksigner，无法在上传端验证签名证书；APP 仍会与手机已安装版本比对签名';
        }
        return array('metadata'=>$metadata, 'warning'=>implode('；',$warnings));
    }

    private function publishManagedAppUpdate()
    {
        $versionName = trim((string)$this->request->post('version_name',''));
        $versionCode = intval($this->request->post('version_code',0));
        $notes = trim((string)$this->request->post('release_notes',''));
        $force = intval($this->request->post('force_update',0)) === 1 ? 1 : 0;
        $minimum = max(0,intval($this->request->post('min_version_code',0)));
        if (!preg_match('/^[0-9]+(?:\\.[0-9]+){1,3}$/',$versionName) || $versionCode < 1 || $minimum > $versionCode) return '版本名称、内部版本号或最低允许版本号不正确。';
        if (strlen($notes) > 30000) return '更新日志过长，请控制在 30000 字节以内。';
        if (!isset($_FILES['apk']) || !is_array($_FILES['apk']) || intval($_FILES['apk']['error']) !== UPLOAD_ERR_OK) return '请先选择 APK 文件并确认上传成功。';
        $upload = $_FILES['apk'];
        $existingRelease = Db::name('apptvhome_update_release')->where('id',1)->find();
        if ($existingRelease && $versionCode <= intval($existingRelease['version_code'])) {
            return '新版本内部版本号必须大于当前已发布版本；如需回退，请先发布一个更高版本号的回退包。';
        }
        $size = intval($upload['size']);
        if ($size < 1024 || $size > 200 * 1024 * 1024 || !is_uploaded_file($upload['tmp_name'])) return 'APK 文件大小无效，最大允许 200 MB。';
        $fp = @fopen($upload['tmp_name'],'rb');
        $magic = $fp ? fread($fp,4) : '';
        if ($fp) fclose($fp);
        if ($magic !== "PK\x03\x04") return '上传文件不是有效的 APK/ZIP 安装包。';
        if (!class_exists('ZipArchive')) return '服务器未启用 PHP ZipArchive，无法检查 APK 结构。';
        $zip = new \ZipArchive();
        if ($zip->open($upload['tmp_name']) !== true || $zip->locateName('AndroidManifest.xml') === false) {
            if (is_object($zip)) @$zip->close();
            return 'APK 文件结构校验失败，缺少 AndroidManifest.xml。';
        }
        $zip->close();
        $directory = $this->appUpdateStorageDirectory();
        if (!$directory) return '无法创建私有更新目录：CMS 运行目录和系统临时目录均不可写，或位于网站公开目录内。请检查 PHP-FPM 对 runtime/tmp 目录的写入权限。';
        $realDirectory = realpath($directory);
        $documentRoot = isset($_SERVER['DOCUMENT_ROOT']) ? realpath($_SERVER['DOCUMENT_ROOT']) : false;
        if (!$realDirectory || is_link($directory) || ($documentRoot && strpos($realDirectory, $documentRoot) === 0)) return '更新文件目录未能确认位于网站公开目录之外，已拒绝上传。';
        if (!is_writable($directory)) return '私有更新目录不可写。';
        try { $fileName = 'app-' . $versionCode . '-' . bin2hex(random_bytes(8)) . '.apk'; }
        catch (\Exception $e) { return '无法生成安全文件名。'; }
        $target = $realDirectory . DIRECTORY_SEPARATOR . $fileName;
        if (!move_uploaded_file($upload['tmp_name'],$target)) return 'APK 保存失败，请检查目录权限。';
        @chmod($target,0640);
        $digest = hash_file('sha256',$target);
        if (!$digest || !preg_match('/^[a-f0-9]{64}$/i',$digest)) { @unlink($target); return '无法计算 APK SHA256，发布已取消。'; }
        $previousPath = $existingRelease && !empty($existingRelease['apk_path']) ? $existingRelease['apk_path'] : '';
        $inspection = $this->inspectManagedApk($target,$versionName,$versionCode,$previousPath);
        if (!empty($inspection['error'])) { @unlink($target); return $inspection['error']; }
        $now = time();
        $data = array(
            'version_name'=>$versionName,'version_code'=>$versionCode,'apk_path'=>$target,
            'apk_sha256'=>$digest,'apk_size'=>$size,'release_notes'=>$notes,
            'force_update'=>$force,'min_version_code'=>$minimum,'status'=>1,
            'published_at'=>$now,'updated_at'=>$now
        );
        $existing = Db::name('apptvhome_update_release')->where('id',1)->find();
        if ($existing) {
            try { $this->archiveAppRelease($existing,'new_publish'); }
            catch (\Exception $e) { @unlink($target); return '保存历史版本失败，发布已取消。'; }
            Db::name('apptvhome_update_release')->where('id',1)->update($data);
        }
        else Db::name('apptvhome_update_release')->insert(array_merge(array('id'=>1),$data));
        UpdateSecurity::logEvent('publish',UpdateSecurity::ipHash(),'',0,'管理员发布 APP v'.$versionName.'（'.$versionCode.'）');
        return 'APP v'.$versionName.' 已发布，SHA256 已生成，APK 存放在网站公开目录之外。'.(!empty($inspection['warning']) ? ' 注意：'.$inspection['warning'].'。' : ' APK 元数据与签名检查已通过。');
    }


    private function archiveAppRelease($release, $reason)
    {
        if (!is_array($release) || empty($release['version_code'])) return true;
        $snapshot = array();
        foreach (array('version_name','version_code','apk_path','apk_sha256','apk_size','release_notes','force_update','min_version_code','status','published_at','updated_at') as $field) {
            $snapshot[$field] = isset($release[$field]) ? $release[$field] : '';
        }
        $snapshot['archive_reason'] = substr((string)$reason, 0, 80);
        $snapshot['archived_at'] = time();
        Db::name('apptvhome_update_history')->insert($snapshot);
        return true;
    }

    private function receiveUpdateApk($versionCode, $versionName = '', $previousPath = '')
    {
        if (!isset($_FILES['apk']) || !is_array($_FILES['apk']) || intval($_FILES['apk']['error']) !== UPLOAD_ERR_OK) return array('error'=>'请先选择 APK 文件并确认上传成功。');
        $upload = $_FILES['apk'];
        $size = intval($upload['size']);
        if ($size < 1024 || $size > 200 * 1024 * 1024 || !is_uploaded_file($upload['tmp_name'])) return array('error'=>'APK 文件大小无效，最大允许 200 MB。');
        $fp = @fopen($upload['tmp_name'],'rb');
        $magic = $fp ? fread($fp,4) : '';
        if ($fp) fclose($fp);
        if ($magic !== "PK\x03\x04") return array('error'=>'上传文件不是有效的 APK/ZIP 安装包。');
        if (!class_exists('ZipArchive')) return array('error'=>'服务器未启用 PHP ZipArchive，无法检查 APK 结构。');
        $zip = new \ZipArchive();
        if ($zip->open($upload['tmp_name']) !== true || $zip->locateName('AndroidManifest.xml') === false) {
            if (is_object($zip)) @$zip->close();
            return array('error'=>'APK 文件结构校验失败，缺少 AndroidManifest.xml。');
        }
        $zip->close();
        $directory = $this->appUpdateStorageDirectory();
        if (!$directory) return array('error'=>'无法创建网站公开目录之外的私有更新目录，请检查 runtime/tmp 权限。');
        $realDirectory = realpath($directory);
        $documentRoot = isset($_SERVER['DOCUMENT_ROOT']) ? realpath($_SERVER['DOCUMENT_ROOT']) : false;
        if (!$realDirectory || is_link($directory) || ($documentRoot && ($realDirectory === $documentRoot || strpos($realDirectory, rtrim($documentRoot,DIRECTORY_SEPARATOR).DIRECTORY_SEPARATOR) === 0))) return array('error'=>'更新文件目录未能确认位于网站公开目录之外，已拒绝上传。');
        try { $fileName = 'app-' . intval($versionCode) . '-' . bin2hex(random_bytes(8)) . '.apk'; }
        catch (\Exception $e) { return array('error'=>'无法生成安全文件名。'); }
        $target = $realDirectory . DIRECTORY_SEPARATOR . $fileName;
        if (!move_uploaded_file($upload['tmp_name'],$target)) return array('error'=>'APK 保存失败，请检查目录权限。');
        @chmod($target,0640);
        $digest = hash_file('sha256',$target);
        if (!$digest || !preg_match('/^[a-f0-9]{64}$/i',$digest)) { @unlink($target); return array('error'=>'无法计算 APK SHA256。'); }
        $inspection = $this->inspectManagedApk($target,$versionName,$versionCode,$previousPath);
        if (!empty($inspection['error'])) { @unlink($target); return array('error'=>$inspection['error']); }
        return array('path'=>$target,'sha256'=>$digest,'size'=>$size,'warning'=>isset($inspection['warning']) ? $inspection['warning'] : '');
    }

    private function manageAppRelease($action)
    {
        $current = Db::name('apptvhome_update_release')->where('id',1)->find();
        if (!$current) return '当前没有可管理的已发布版本。';
        if ($action === 'edit_release') {
            $name = trim((string)$this->request->post('version_name',''));
            $notes = trim((string)$this->request->post('release_notes',''));
            $minimum = max(0,intval($this->request->post('min_version_code',0)));
            $force = intval($this->request->post('force_update',0)) === 1 ? 1 : 0;
            if (!preg_match('/^[0-9]+(?:\.[0-9]+){1,3}$/',$name) || $minimum > intval($current['version_code']) || strlen($notes) > 30000) return '版本名称、最低允许版本号或更新日志不正确。';
            Db::name('apptvhome_update_release')->where('id',1)->update(array('version_name'=>$name,'release_notes'=>$notes,'min_version_code'=>$minimum,'force_update'=>$force,'updated_at'=>time()));
            UpdateSecurity::logEvent('edit_release',UpdateSecurity::ipHash(),'',0,'管理员编辑 APP v'.$name.' 更新信息');
            return '当前版本信息已保存；APK 文件未更改。';
        }
        if ($action === 'republish_release') {
            if (empty($current['apk_path']) || !is_file($current['apk_path'])) return '当前版本安装包不存在，无法重新发布。';
            Db::name('apptvhome_update_release')->where('id',1)->update(array('status'=>1,'updated_at'=>time()));
            UpdateSecurity::logEvent('republish',UpdateSecurity::ipHash(),'',0,'管理员重新发布 APP v'.$current['version_name']);
            return '当前版本已重新发布。';
        }
        if ($action === 'withdraw_release') {
            Db::name('apptvhome_update_release')->where('id',1)->update(array('status'=>0,'updated_at'=>time()));
            UpdateSecurity::logEvent('withdraw',UpdateSecurity::ipHash(),'',0,'管理员撤回 APP v'.$current['version_name']);
            return '当前版本已撤回，APP 将不再收到该托管版本的更新推送。';
        }
        if ($action === 'replace_apk') {
            $file = $this->receiveUpdateApk(intval($current['version_code']), (string)$current['version_name'], isset($current['apk_path']) ? $current['apk_path'] : '');
            if (!empty($file['error'])) return $file['error'];
            try { $this->archiveAppRelease($current,'replace_apk'); }
            catch (\Exception $e) { @unlink($file['path']); return '保存历史版本失败，未替换当前安装包。'; }
            Db::name('apptvhome_update_release')->where('id',1)->update(array('apk_path'=>$file['path'],'apk_sha256'=>$file['sha256'],'apk_size'=>$file['size'],'updated_at'=>time()));
            UpdateSecurity::logEvent('replace_apk',UpdateSecurity::ipHash(),'',0,'管理员替换 APP v'.$current['version_name'].' 安装包');
            return 'APK 已替换，SHA256 已重新计算；旧安装包已保留在版本历史中。'.(!empty($file['warning']) ? ' 注意：'.$file['warning'].'。' : ' APK 元数据与签名检查已通过。');
        }
        if ($action === 'restore_history') {
            $id = intval($this->request->post('history_id',0));
            $old = Db::name('apptvhome_update_history')->where('id',$id)->find();
            if (!$old || empty($old['apk_path']) || !is_file($old['apk_path'])) return '历史版本不存在或安装包文件已丢失。';
            try { $this->archiveAppRelease($current,'before_restore'); }
            catch (\Exception $e) { return '无法备份当前版本，未执行恢复。'; }
            $data = array();
            foreach (array('version_name','version_code','apk_path','apk_sha256','apk_size','release_notes','force_update','min_version_code','published_at') as $field) $data[$field] = $old[$field];
            $data['status'] = 1; $data['updated_at'] = time();
            Db::name('apptvhome_update_release')->where('id',1)->update($data);
            UpdateSecurity::logEvent('restore_release',UpdateSecurity::ipHash(),'',0,'管理员恢复历史 APP v'.$old['version_name'].'（versionCode '.$old['version_code'].'）');
            return '已恢复历史版本信息。注意：较低 versionCode 的 APK 不会作为更高版本推送给已安装更高版本的用户。';
        }
        if ($action === 'delete_history') {
            $id = intval($this->request->post('history_id',0));
            $old = Db::name('apptvhome_update_history')->where('id',$id)->find();
            if (!$old) return '历史记录不存在。';
            Db::name('apptvhome_update_history')->where('id',$id)->delete();
            $path = isset($old['apk_path']) ? (string)$old['apk_path'] : '';
            $currentPath = isset($current['apk_path']) ? (string)$current['apk_path'] : '';
            $referenced = $path !== '' && ($path === $currentPath || Db::name('apptvhome_update_history')->where('apk_path',$path)->count() > 0);
            if ($path !== '' && !$referenced && is_file($path)) @unlink($path);
            UpdateSecurity::logEvent('delete_history',UpdateSecurity::ipHash(),'',0,'管理员删除 APP 历史版本记录 #'.$id);
            return $referenced ? '历史记录已删除；共享安装包仍被其他版本引用，因此未删除文件。' : '历史记录及其不再引用的安装包已删除。';
        }
        return '未知版本管理操作。';
    }

    public function downloadHistory()
    {
        $id = max(0, intval($this->request->get('id',0)));
        $row = $id ? Db::name('apptvhome_update_history')->where('id',$id)->find() : null;
        $path = $row && !empty($row['apk_path']) ? (string)$row['apk_path'] : '';
        $real = $path !== '' ? realpath($path) : false;
        $validFile = $real && is_file($real) && !is_link($path) && preg_match('/^app-[0-9]+-[a-f0-9]{16}\.apk$/i', basename($real));
        $validDirectory = $real && preg_match('~[/\\\\]apptvhome_private_updates_[a-f0-9]{16}[/\\\\][^/\\\\]+$~i', $real);
        $doc = isset($_SERVER['DOCUMENT_ROOT']) ? realpath($_SERVER['DOCUMENT_ROOT']) : false;
        $publicPath = $doc && $real && ($real === $doc || strpos($real, rtrim($doc,DIRECTORY_SEPARATOR).DIRECTORY_SEPARATOR) === 0);
        if (!$row || !$validFile || !$validDirectory || $publicPath) {
            http_response_code(404);
            exit('历史 APK 不存在或路径不安全。');
        }
        if (!headers_sent()) {
            header('Content-Type: application/vnd.android.package-archive');
            header('Content-Length: '.filesize($real));
            header('Content-Disposition: attachment; filename="app-'.intval($row['version_code']).'.apk"');
            header('X-Content-Type-Options: nosniff');
            header('Cache-Control: private, no-store');
        }
        readfile($real);
        exit;
    }

    public function updates()
    {
        $message = '';
        if ($this->request->isPost()) {
            $action = trim((string)$this->request->post('action',''));
            if ($action === 'publish_app') {
                $message = $this->publishManagedAppUpdate();
            } elseif (in_array($action,array('edit_release','replace_apk','withdraw_release','republish_release','restore_history','delete_history'),true)) {
                $message = $this->manageAppRelease($action);
            } elseif ($action === 'save_policy') {
                $currentPolicy = UpdateSecurity::policy();
                $values = array(
                    'enabled'=>intval($this->request->post('enabled',0)) === 1 ? 1 : 0,
                    'check_ip_10m'=>max(1,min(30,intval($this->request->post('check_ip_10m',10)))),
                    'grant_ip_1m'=>max(1,min(30,intval($this->request->post('grant_ip_1m',5)))),
                    'grant_device_10m'=>max(1,min(20,intval($this->request->post('grant_device_10m',3)))),
                    'ip_daily_bytes'=>max(10,min(10240,intval($this->request->post('ip_daily_mb',500))))*1024*1024,
                    'device_daily_bytes'=>max(10,min(20480,intval($this->request->post('device_daily_mb',1024))))*1024*1024,
                    'global_daily_bytes'=>max(1,min(2048,intval($this->request->post('global_daily_gb',max(1,round($currentPolicy['global_daily_bytes']/1073741824))))))*1024*1024*1024,
                    'max_ip_concurrent'=>max(1,min(10,intval($this->request->post('max_ip_concurrent',2)))),
                    'max_global_concurrent'=>max(1,min(100,intval($this->request->post('max_global_concurrent',3)))),
                    'token_ttl'=>max(300,min(3600,intval($this->request->post('token_ttl',1800)))),
                    'updated_at'=>time()
                );
                Db::name('apptvhome_update_policy')->where('id',1)->update($values);
                $message = '更新安全策略已保存。';
            }
        }
        if (intval($this->request->get('refresh',0)) === 1) { Cache::rm('apptvhome_latest_release'); Cache::rm('apptvhome_latest_plugin_release_v2'); }
        $release = $this->latestGithubRelease();
        $current = $this->currentPluginVersion();
        $latest = $release ? ltrim((string)$release['tag_name'], 'vV') : '';
        $assets = array();
        if ($release) foreach ($release['assets'] as $asset) if (!empty($asset['name'])) $assets[$asset['name']] = $asset;
        $appRelease = Db::name('apptvhome_update_release')->where('id',1)->find();
        // All history rows remain stored; only the admin display is paginated.
        $historyPage = max(1, intval($this->request->get('history_page',1)));
        $historyPageSize = 20;
        $historyTotal = Db::name('apptvhome_update_history')->count();
        $historyPages = max(1, (int)ceil($historyTotal / $historyPageSize));
        if ($historyPage > $historyPages) $historyPage = $historyPages;
        $appHistory = Db::name('apptvhome_update_history')->order('archived_at desc,id desc')
            ->limit(($historyPage - 1) * $historyPageSize, $historyPageSize)->select();
        foreach ($appHistory ?: array() as &$historyRow) $historyRow['apk_exists'] = !empty($historyRow['apk_path']) && is_file($historyRow['apk_path']);
        unset($historyRow);
        $policy = UpdateSecurity::policy();
        $todayUsage = Db::name('apptvhome_update_usage')->where(array(
            'usage_day'=>date('Y-m-d'),'scope_type'=>'global','scope_key'=>hash('sha256','global')
        ))->find();
        $policy['ip_daily_mb'] = intval($policy['ip_daily_bytes']/1048576);
        $policy['device_daily_mb'] = intval($policy['device_daily_bytes']/1048576);
        $policy['global_daily_gb'] = round($policy['global_daily_bytes']/1073741824,2);
        $todayUsageGb = round((isset($todayUsage['bytes_reserved']) ? intval($todayUsage['bytes_reserved']) : 0)/1073741824,3);
        $eventOptions = array('blocked','grant','download_denied','download','publish','edit_release','republish','withdraw','replace_apk','restore_release','delete_history');
        $eventFilter = trim((string)$this->request->get('event',''));
        $eventKeyword = trim((string)$this->request->get('keyword',''));
        $logQuery = Db::name('apptvhome_update_log');
        if ($eventFilter !== '' && in_array($eventFilter,$eventOptions,true)) $logQuery->where('event',$eventFilter);
        if ($eventKeyword !== '') $logQuery->where('detail','like','%'.$eventKeyword.'%');
        $updateLogs = $logQuery->order('id desc')->limit(12)->select();
        return $this->fetch('admin/updates', array(
            'current_version'=>$current, 'latest_version'=>$latest,
            'release'=>$release, 'has_package'=>isset($assets['AppleTV-AppleCMS-Homepage-Plugin.zip']),
            'update_available'=>$latest !== '' && version_compare($latest,$current,'>'),
            'message'=>$message, 'app_release'=>$appRelease ?: array(), 'app_history'=>$appHistory ?: array(),
            'history_page'=>$historyPage, 'history_pages'=>$historyPages, 'history_total'=>$historyTotal,
            'update_policy'=>$policy, 'today_update_usage'=>$todayUsage ?: array(), 'today_usage_gb'=>$todayUsageGb,
            'update_logs'=>$updateLogs ?: array(), 'event_options'=>$eventOptions, 'event_filter'=>$eventFilter, 'event_keyword'=>$eventKeyword
        ));
    }


    public function installUpdate()
    {
        $message = '';
        $release = $this->latestGithubRelease();
        if (!$release) {
            $message = '无法连接更新服务器，请检查服务器是否允许访问 api.github.com。';
        } else {
            $asset = null;
            foreach ($release['assets'] as $item) if (isset($item['name']) && $item['name'] === 'AppleTV-AppleCMS-Homepage-Plugin.zip') $asset = $item;
            if (!$asset || empty($asset['browser_download_url'])) {
                $message = '最新版本没有可用的 CMS 插件安装包。';
            } elseif (!class_exists('ZipArchive')) {
                $message = '服务器未启用 PHP ZipArchive 扩展，无法安全解压更新包。';
            } else {
                $zipPath = tempnam(sys_get_temp_dir(), 'apptv_plugin_');
                $downloaded = false;
                if (function_exists('curl_init')) {
                    $ch = curl_init($asset['browser_download_url']);
                    $fp = fopen($zipPath, 'wb');
                    curl_setopt_array($ch, array(CURLOPT_FILE=>$fp,CURLOPT_FOLLOWLOCATION=>true,
                        CURLOPT_CONNECTTIMEOUT=>10,CURLOPT_TIMEOUT=>120,
                        CURLOPT_USERAGENT=>'YSMao-CMS-Updater'));
                    $ok = curl_exec($ch);
                    $status = intval(curl_getinfo($ch, CURLINFO_HTTP_CODE));
                    curl_close($ch); fclose($fp);
                    $downloaded = $ok && $status >= 200 && $status < 300 && filesize($zipPath) > 1024;
                } else {
                    $bytes = @file_get_contents($asset['browser_download_url']);
                    if (is_string($bytes) && strlen($bytes) > 1024) $downloaded = file_put_contents($zipPath,$bytes) !== false;
                }

                $expectedDigest = isset($asset['digest']) ? preg_replace('/^sha256:/i','',(string)$asset['digest']) : '';
                if ($expectedDigest === '') $expectedDigest = $this->releaseChecksum($release,'AppleTV-AppleCMS-Homepage-Plugin.zip');
                if ($downloaded && (!preg_match('/^[a-f0-9]{64}$/i', $expectedDigest))) {
                    $downloaded = false;
                    $message = '更新服务器未提供有效 SHA256，已拒绝安装。';
                }
                if ($downloaded) {
                    $zipBytes = @filesize($zipPath);
                    if (!$zipBytes || $zipBytes > 50 * 1024 * 1024) {
                        $downloaded = false;
                        $message = '插件包超过安全大小限制，已拒绝安装。';
                    } else {
                        $actualDigest = hash_file('sha256',$zipPath);
                        if (!$actualDigest || !hash_equals(strtolower($expectedDigest),strtolower($actualDigest))) {
                            $downloaded = false;
                            $message = '插件包 SHA256 校验失败，已拒绝安装。';
                        }
                    }
                }
                if (!$downloaded) {
                    if ($message === '') $message = '插件包下载失败，请检查服务器网络或稍后重试。';
                } else {
                    // Stage beside the addon so final rename stays on the same filesystem.
                    $addonRoot = dirname(ADDON_PATH . 'apptvhome');
                    $tempRoot = $addonRoot . DIRECTORY_SEPARATOR . '.apptv_stage_' . uniqid();
                    $stagePlugin = $tempRoot . DIRECTORY_SEPARATOR . 'apptvhome';
                    @mkdir($stagePlugin, 0755, true);
                    $zip = new \ZipArchive();
                    if ($zip->open($zipPath) !== true) {
                        $message = '更新包损坏，无法打开 ZIP 文件。';
                    } else {
                        $safe = $zip->numFiles > 0 && $zip->numFiles <= 300;
                        $totalUncompressed = 0;
                        for ($i=0; $safe && $i<$zip->numFiles; $i++) {
                            $rawName = $zip->getNameIndex($i);
                            $name = str_replace('\\','/',(string)$rawName);
                            $stat = $zip->statIndex($i);
                            $entrySize = isset($stat['size']) ? intval($stat['size']) : -1;
                            $compressedSize = isset($stat['comp_size']) ? intval($stat['comp_size']) : 0;
                            $segments = explode('/', trim($name, '/'));
                            if ($rawName === false || strpos($name, chr(0)) !== false ||
                                strpos($name,'apptvhome/') !== 0 || substr($name,0,1) === '/' ||
                                preg_match('/^[a-zA-Z]:/', $name) || in_array('..',$segments,true) ||
                                in_array('.',$segments,true) || $entrySize < 0 || $entrySize > 20 * 1024 * 1024) {
                                $safe = false; break;
                            }
                            $totalUncompressed += $entrySize;
                            if ($totalUncompressed > 100 * 1024 * 1024 ||
                                ($entrySize > 1024 * 1024 && $compressedSize > 0 && $entrySize / $compressedSize > 200)) {
                                $safe = false; break;
                            }
                            if (substr($name,-1) === '/') { @mkdir($tempRoot . DIRECTORY_SEPARATOR . rtrim($name,'/'),0755,true); continue; }
                            $target = $tempRoot . DIRECTORY_SEPARATOR . $name;
                            @mkdir(dirname($target),0755,true);
                            $in = $zip->getStream($rawName);
                            if (!$in) { $safe = false; break; }
                            $out = fopen($target,'wb');
                            if (!$out) { fclose($in); $safe = false; break; }
                            $copied = stream_copy_to_stream($in,$out,20 * 1024 * 1024 + 1);
                            fclose($in); fclose($out);
                            if ($copied === false || $copied !== $entrySize) { $safe = false; break; }
                        }
                        $zip->close();
                        if (!$safe || !is_file($stagePlugin . DIRECTORY_SEPARATOR . 'version.php') ||
                            !is_file($stagePlugin . DIRECTORY_SEPARATOR . 'controller' . DIRECTORY_SEPARATOR . 'Api.php')) {
                            $message = '更新包目录结构或完整性校验失败，原插件未修改。';
                        } else {
                            $targetPlugin = ADDON_PATH . 'apptvhome';

                            // Preserve the installed plugin's enabled state and administrator settings
                            // before replacing the directory with the release archive.
                            $oldInfo = is_file($targetPlugin . DS . 'info.ini')
                                ? @parse_ini_file($targetPlugin . DS . 'info.ini', false, INI_SCANNER_RAW) : array();
                            $oldConfigSchema = is_file($targetPlugin . DS . 'config.php')
                                ? @include $targetPlugin . DS . 'config.php' : false;
                            $newConfigSchema = is_file($stagePlugin . DS . 'config.php')
                                ? @include $stagePlugin . DS . 'config.php' : false;

                            if (!is_array($oldConfigSchema) || !is_array($newConfigSchema)) {
                                $message = '无法读取当前插件配置，已取消更新以避免覆盖原有设置。';
                            } else {
                                $oldValues = array();
                                foreach ($oldConfigSchema as $oldItem) {
                                    if (isset($oldItem['name']) && array_key_exists('value', $oldItem)) {
                                        $oldValues[$oldItem['name']] = $oldItem['value'];
                                    }
                                }
                                foreach ($newConfigSchema as &$newItem) {
                                    if (isset($newItem['name']) && array_key_exists($newItem['name'], $oldValues)) {
                                        $newItem['value'] = $oldValues[$newItem['name']];
                                    }
                                }
                                unset($newItem);
                                $configCode = "<?php\nreturn " . var_export($newConfigSchema, true) . ";\n";
                                if (@file_put_contents($stagePlugin . DS . 'config.php', $configCode, LOCK_EX) === false) {
                                    $message = '无法迁移原有插件配置，已取消更新。';
                                }
                            }

                            // info.ini is shipped with a default state; carry forward the installed state.
                            if ($message === '' && isset($oldInfo['state']) && is_file($stagePlugin . DS . 'info.ini')) {
                                $newInfoText = @file_get_contents($stagePlugin . DS . 'info.ini');
                                if (is_string($newInfoText)) {
                                    $stateValue = preg_match('/^\\s*state\\s*=\\s*(.*)$/mi', $newInfoText)
                                        ? preg_replace('/^\\s*state\\s*=\\s*.*$/mi', 'state = ' . (intval($oldInfo['state']) ? '1' : '0'), $newInfoText, 1)
                                        : rtrim($newInfoText) . "\nstate = " . (intval($oldInfo['state']) ? '1' : '0') . "\n";
                                    if (@file_put_contents($stagePlugin . DS . 'info.ini', $stateValue, LOCK_EX) === false) {
                                        $message = '无法保留插件启用状态，已取消更新。';
                                    }
                                }
                            }

                            $backupRoot = dirname($targetPlugin) . DS . '.apptvhome-backups';
                            if (!is_dir($backupRoot)) @mkdir($backupRoot,0755,true);
                            $backupPath = $backupRoot . DS . 'apptvhome-' . date('Ymd-His');
                            if ($message !== '') {
                                // Validation or migration failed before touching the live plugin.
                            } elseif (!is_dir($backupRoot) || !is_writable(dirname($targetPlugin)) || !is_writable($backupRoot)) {
                                $message = '插件目录或备份目录不可写，请检查 addons 目录权限。';
                            } elseif (!@rename($targetPlugin,$backupPath)) {
                                $message = '无法备份当前插件，更新已取消。';
                            } elseif (!@rename($stagePlugin,$targetPlugin)) {
                                @rename($backupPath,$targetPlugin);
                                $message = '新版本安装失败，已尝试自动恢复旧版本。';
                            } else {
                                $message = '插件已更新至 ' . htmlspecialchars(ltrim((string)$release['tag_name'],'vV'),ENT_QUOTES,'UTF-8') . '；原启用状态和后台配置已保留。旧版本备份位于 addons/.apptvhome-backups。';
                            }
                        }
                    }
                    $this->removeUpdateDirectory($tempRoot);
                }
                @unlink($zipPath);
            }
        }
        $release = $this->latestGithubRelease();
        $current = $this->currentPluginVersion();
        $latest = $release ? ltrim((string)$release['tag_name'],'vV') : '';
        $assets = array();
        if ($release) foreach ($release['assets'] as $asset) if (!empty($asset['name'])) $assets[$asset['name']] = $asset;
        return $this->fetch('admin/updates',array(
            'current_version'=>$current,'latest_version'=>$latest,'release'=>$release,
            'has_package'=>isset($assets['AppleTV-AppleCMS-Homepage-Plugin.zip']),
            'update_available'=>$latest !== '' && version_compare($latest,$current,'>'),
            'message'=>$message
        ));
    }

    public function members()
    {
        Schema::ensure();
        $message = '';
        if ($this->request->isPost()) {
            $action = trim((string)$this->request->post('action', 'save'));
            if ($action === 'delete') {
                $uid = intval($this->request->post('user_id',0));
                $user = $uid > 0 ? Db::name('user')->where('user_id',$uid)->field('user_id,user_name')->find() : false;
                if (!$user) $message = '删除失败：账号不存在或编号无效。';
                else {
                    Db::startTrans();
                    try {
                        // Serialize against sessionStart(), which locks this same CMS user row.
                        $lockedUser = Db::name('user')->where('user_id',$uid)->lock(true)->find();
                        if (!$lockedUser) throw new \Exception('账号已不存在。');
                        // Keep registration/device history and redeem rows for quota enforcement and audit.
                        Db::name('apptvhome_session')->where('user_id',$uid)->delete();
                        Db::name('apptvhome_member')->where('user_id',$uid)->delete();
                        Db::name('apptvhome_registration_reservation')->where('user_id',$uid)->delete();
                        $deleted = Db::name('user')->where('user_id',$uid)->delete();
                        if (!$deleted) throw new \Exception('AppleCMS 用户记录未能删除。');
                        Db::commit();
                        $message = '账号已永久删除；历史卡密兑换记录、注册额度和设备历史均已保留。';
                    } catch (\Throwable $e) {
                        Db::rollback();
                        \think\Log::record('apptvhome admin member delete: '.$e->getMessage(), 'error');
                        $message = '删除失败，未完成本次操作：'.$e->getMessage();
                    }
                }
            } elseif ($action === 'disable' || $action === 'enable') {
                $uid = intval($this->request->post('user_id',0));
                if ($uid < 1) $message = '操作失败：用户编号无效。';
                else {
                    $status = $action === 'enable' ? 1 : 0;
                    $updated = Db::name('user')->where('user_id',$uid)->update(array('user_status'=>$status));
                    $message = $updated === false ? '操作失败，请检查数据库日志。' : ($status ? '账号已恢复启用。' : '账号已禁用，不能再登录。');
                }
            } elseif ($action === 'bulk_days') {
                $scope = $this->request->post('scope', 'selected') === 'all' ? 'all' : 'selected';
                $op = $this->request->post('operation', 'add') === 'subtract' ? 'subtract' : 'add';
                $days = max(1, min(36500, intval($this->request->post('days', 0))));
                $ids = array_values(array_unique(array_filter(array_map('intval', $this->request->post('user_ids/a', array())))));
                if ($scope === 'selected' && !$ids) $message = '请先勾选需要调整的账号。';
                else {
                    $vip = Db::name('group')->where('group_status',1)->where('group_id','>',2)->order('group_id asc')->find();
                    if (!$vip) $message = '未找到启用的 VIP 会员组，请先在 AppleCMS 后台创建会员组。';
                    else {
                        $done = 0; $lastId = 0; $failed = false;
                        do {
                            $q = Db::name('user');
                            if ($scope === 'selected') $q->where('user_id','in',$ids);
                            else $q->where('user_id','>',$lastId);
                            $rows = $q->field('user_id,group_id,user_end_time')->order('user_id asc')
                                ->limit($scope === 'all' ? 500 : count($ids))->select();
                            if (!$rows || count($rows) === 0) break;
                            Db::startTrans();
                            try {
                                foreach ($rows as $row) {
                                    $uid = intval($row['user_id']);
                                    $meta = Db::name('apptvhome_member')->where('user_id',$uid)->find();
                                    $vipEnd = $meta && isset($meta['vip_expires_at']) ? intval($meta['vip_expires_at']) : 0;
                                    $experienceEnd = $meta && isset($meta['experience_expires_at']) ? intval($meta['experience_expires_at']) : 0;
                                    if ($vipEnd <= 0 && $experienceEnd <= 0 && intval($row['user_end_time']) > 0) {
                                        if ($meta && isset($meta['member_type']) && $meta['member_type'] === 'experience') $experienceEnd = intval($row['user_end_time']);
                                        else $vipEnd = intval($row['user_end_time']);
                                    }
                                    if ($op === 'add') $vipEnd = max($vipEnd,time()) + $days*86400;
                                    else {
                                        if ($vipEnd <= 0) continue;
                                        $vipEnd = max(0,$vipEnd-$days*86400);
                                    }
                                    $groupId = $vipEnd > time() ? (string)$row['group_id'] : '2';
                                    if ($vipEnd > time() && intval($groupId) <= 2) $groupId = (string)$vip['group_id'];
                                    Db::name('user')->where('user_id',$uid)->update(array('group_id'=>$groupId,'user_end_time'=>$vipEnd > time() ? $vipEnd : 0));
                                    $memberType = $vipEnd > time() ? 'vip' : ($experienceEnd > time() ? 'experience' : 'none');
                                    $data = array('member_type'=>$memberType,'vip_expires_at'=>$vipEnd,'experience_expires_at'=>$experienceEnd,'updated_at'=>time());
                                    if ($meta) Db::name('apptvhome_member')->where('user_id',$uid)->update($data);
                                    else Db::name('apptvhome_member')->insert(array_merge(array('user_id'=>$uid),$data));
                                    $done++;
                                }
                                Db::commit();
                            } catch (\Exception $e) {
                                Db::rollback(); $failed = true; $message = '批量调整失败，已回滚当前批次：'.$e->getMessage(); break;
                            }
                            if ($scope === 'all') $lastId = intval($rows[count($rows)-1]['user_id']);
                        } while ($scope === 'all' && count($rows) === 500 && !$failed);
                        if (!$failed) $message = '批量调整完成，成功处理 '.$done.' 个账号。';
                    }
                }
            } else {
                $uid = intval($this->request->post('user_id',0));
                $gid = intval($this->request->post('group_id',2));
                $vipEndInput = trim((string)$this->request->post('vip_expires_at',''));
                $experienceEndInput = trim((string)$this->request->post('experience_expires_at',''));
                $nickname = trim((string)$this->request->post('user_nick_name',''));
                $email = trim((string)$this->request->post('user_email',''));
                $newPassword = trim((string)$this->request->post('new_password',''));
                $deviceLimitInput = intval($this->request->post('device_limit',0));
                $deviceLimit = max(0,min(100,$deviceLimitInput));
                $user = Db::name('user')->where('user_id',$uid)->find();
                $group = Db::name('group')->where('group_id',$gid)->where('group_status',1)->find();
                $vipEnd = $vipEndInput !== '' ? (strtotime(str_replace('T',' ',$vipEndInput)) ?: 0) : 0;
                $experienceEnd = $experienceEndInput !== '' ? (strtotime(str_replace('T',' ',$experienceEndInput)) ?: 0) : 0;
                $end = max($vipEnd,$experienceEnd);
                if (!$user || !$group) $message = '保存失败：用户或会员组不存在。';
                elseif ($gid > 2 && (!$vipEnd || $vipEnd <= time())) $message = 'SVIP 会员必须设置晚于当前时间的 SVIP 到期时间。';
                elseif ($email !== '' && !filter_var($email,FILTER_VALIDATE_EMAIL)) $message = '邮箱格式不正确。';
                elseif ($email !== '' && Db::name('user')->where('user_email',$email)->where('user_id','<>',$uid)->count() > 0) $message = '该邮箱已被其他账号使用。';
                elseif ($newPassword !== '' && strlen($newPassword) < 6) $message = '新密码至少需要6位。';
                elseif ($deviceLimitInput < 0 || $deviceLimitInput > 100) $message = '设备上限必须在0到100之间。';
                else {
                    $saveData = array(
                        'user_id' => $uid, 'user_name' => $user['user_name'],
                        'group_id' => (string)($vipEnd > time() ? ($gid > 2 ? $gid : intval(Db::name('group')->where('group_status',1)->where('group_id','>',2)->order('group_id asc')->value('group_id'))) : '2'), 'user_end_time' => intval($vipEnd > time() ? $vipEnd : 0),
                        'user_nick_name' => $nickname, 'user_email' => $email
                    );
                    // 直接写用户表，但密码必须遵循 AppleCMS 原生按列宽选择哈希的规则。
                    if ($newPassword !== '') {
                        // 兼容不同 AppleCMS V10 版本：新版本按列宽使用 bcrypt，
                        // 旧版本没有该 helper 时沿用原生 MD5 密码格式。
                        if (function_exists('mac_hash_password_for_column')) {
                            $saveData['user_pwd'] = mac_hash_password_for_column($newPassword, 'user', 'user_pwd');
                        } elseif (function_exists('mac_pwd_column_fits_hash') && function_exists('mac_hash_password') && mac_pwd_column_fits_hash('user', 'user_pwd')) {
                            $saveData['user_pwd'] = mac_hash_password($newPassword);
                        } else {
                            $saveData['user_pwd'] = md5($newPassword);
                        }
                    }
                    Db::startTrans();
                    try {
                        $updated = Db::name('user')->where('user_id',$uid)->update($saveData);
                        if ($updated === false) throw new \Exception('用户资料写入失败。');
                        $meta = Db::name('apptvhome_member')->where('user_id',$uid)->find();
                        $memberType = $vipEnd > time() ? 'vip' : ($experienceEnd > time() ? 'experience' : 'none');
                        $membershipData = array('member_type'=>$memberType,'vip_expires_at'=>intval($vipEnd),'experience_expires_at'=>intval($experienceEnd),'device_limit'=>$deviceLimit,'updated_at'=>time());
                        if ($meta) Db::name('apptvhome_member')->where('user_id',$uid)->update($membershipData);
                        else Db::name('apptvhome_member')->insert(array_merge(array('user_id'=>$uid),$membershipData));
                        Db::commit();
                        $message = '会员资料已保存'.($newPassword !== '' ? '，登录密码已重置。' : '。');
                    } catch (\Exception $e) {
                        Db::rollback();
                        \think\Log::record('apptvhome admin member save: '.$e->getMessage(), 'error');
                        $message = '保存失败：'.$e->getMessage();
                    }
                }
            }
        }

        $keyword = trim((string)$this->request->get('wd',''));
        $perPage = 20;
        $countQuery = Db::name('user');
        if ($keyword !== '') $countQuery->where('user_name|user_email','like','%'.$keyword.'%');
        $totalUsers = intval($countQuery->count());
        $totalPages = max(1, intval(ceil($totalUsers / $perPage)));
        $page = max(1, min($totalPages, intval($this->request->get('page',1))));
        $q = Db::name('user');
        if ($keyword !== '') $q->where('user_name|user_email','like','%'.$keyword.'%');
        $users = $q->field('user_id,user_name,user_email,user_nick_name,group_id,user_end_time,user_status')
            ->order('user_id desc')->limit(($page - 1) * $perPage, $perPage)->select();
        $groups = Db::name('group')->where('group_status',1)->order('group_id asc')->field('group_id,group_name')->select();
        $groupMap = array(); foreach ($groups ?: array() as $g) $groupMap[intval($g['group_id'])] = $g['group_name'];
        $users = is_array($users) ? $users : array();
        foreach ($users as &$u) {
            $gids = array_map('intval',explode(',',(string)$u['group_id']));
            $u['current_group_id'] = $gids ? max($gids) : 2;
            $names = array(); foreach ($gids as $id) if (isset($groupMap[$id])) $names[] = $groupMap[$id];
            $u['group_name'] = implode('、',$names);
            $meta = Db::name('apptvhome_member')->where('user_id',intval($u['user_id']))->find();
            $vipEnd = $meta && isset($meta['vip_expires_at']) ? intval($meta['vip_expires_at']) : 0;
            $experienceEnd = $meta && isset($meta['experience_expires_at']) ? intval($meta['experience_expires_at']) : 0;
            if ($vipEnd <= 0 && $experienceEnd <= 0 && intval($u['user_end_time']) > 0) {
                if ($meta && isset($meta['member_type']) && $meta['member_type'] === 'experience') $experienceEnd = intval($u['user_end_time']);
                else $vipEnd = intval($u['user_end_time']);
            }
            $u['vip_expires_at_input'] = $vipEnd > 0 ? date('Y-m-d\\TH:i',$vipEnd) : '';
            $u['experience_expires_at_input'] = $experienceEnd > 0 ? date('Y-m-d\\TH:i',$experienceEnd) : '';
            $u['vip_expires_at'] = $vipEnd;
            $u['experience_expires_at'] = $experienceEnd;
            $u['device_limit'] = $meta && isset($meta['device_limit']) ? max(0,min(100,intval($meta['device_limit']))) : 0;
        }
        unset($u);
        return $this->fetch('admin/members',array(
            'users'=>$users,'groups'=>$groups ?: array(),'keyword'=>$keyword,'message'=>$message,
            'page'=>$page,'total_pages'=>$totalPages,'total_users'=>$totalUsers,
            'keyword_encoded'=>rawurlencode($keyword)
        ));
    }

    public function cards()
    {
        $message = '';
        $generated = array();
        if ($this->request->isPost()) {
            $action = $this->request->post('action', 'generate');
            if ($action === 'disable' || $action === 'enable') {
                $id = intval($this->request->post('id', 0));
                if ($id > 0) {
                    Db::name('apptvhome_card')->where('id', $id)->update(array('status' => $action === 'enable' ? 1 : 0));
                    $message = $action === 'enable' ? '卡密已启用。' : '卡密已禁用。';
                } else $message = '操作失败：卡密编号无效。';
            } elseif ($action === 'delete') {
                $id = intval($this->request->post('id',0));
                if ($id < 1) $message = '删除失败：卡密编号无效。';
                else {
                    Db::startTrans();
                    try {
                        // Lock the same card row used by redeem(), preventing a concurrent redemption/deletion race.
                        $card = Db::name('apptvhome_card')->where('id',$id)->lock(true)->find();
                        if (!$card) $message = '删除失败：卡密不存在。';
                        elseif (intval($card['used_count']) > 0 || Db::name('apptvhome_redeem')->where('card_id',$id)->count() > 0) $message = '该卡密已有兑换记录，为保留审计数据，禁止删除；可以禁用。';
                        else { Db::name('apptvhome_card')->where('id',$id)->delete(); $message = '未使用卡密已删除。'; }
                        Db::commit();
                    } catch (\Throwable $e) {
                        Db::rollback();
                        \think\Log::record('apptvhome admin card delete: '.$e->getMessage(), 'error');
                        $message = '删除失败：'.$e->getMessage();
                    }
                }
            } elseif ($action === 'bulk_delete') {
                $ids = array_values(array_unique(array_filter(array_map('intval',$this->request->post('card_ids/a',array())))));
                sort($ids);
                if (!$ids) $message = '请先勾选需要删除的卡密。';
                else {
                    $deleted = 0; $skipped = 0;
                    Db::startTrans();
                    try {
                        foreach ($ids as $id) {
                            $card = Db::name('apptvhome_card')->where('id',$id)->lock(true)->find();
                            if (!$card) continue;
                            if (intval($card['used_count']) > 0 || Db::name('apptvhome_redeem')->where('card_id',$id)->count() > 0) { $skipped++; continue; }
                            Db::name('apptvhome_card')->where('id',$id)->delete(); $deleted++;
                        }
                        Db::commit();
                        $message = '批量删除完成：删除 '.$deleted.' 张，因已有兑换记录而保留 '.$skipped.' 张。';
                    } catch (\Throwable $e) {
                        Db::rollback();
                        \think\Log::record('apptvhome admin bulk card delete: '.$e->getMessage(), 'error');
                        $message = '批量删除失败，未执行本次删除：'.$e->getMessage();
                    }
                }
            } else {
                $type = $this->request->post('card_type', 'vip') === 'experience' ? 'experience' : 'vip';
                $days = max(1, min(36500, intval($this->request->post('days', 3))));
                $count = max(1, min(500, intval($this->request->post('count', 1))));
                $maxUses = max(1, min(100000, intval($this->request->post('max_uses', 1))));
                $perUser = max(1, min(1000, intval($this->request->post('per_user_limit', 1))));
                $validDays = max(0, min(3650, intval($this->request->post('valid_days', 0))));
                $remark = trim((string)$this->request->post('remark',''));
                if (function_exists('mb_substr')) $remark = mb_substr($remark,0,80,'UTF-8');
                else $remark = substr($remark,0,240);
                if ($type === 'vip') { $maxUses = 1; $perUser = 1; }
                $batch = date('YmdHis').strtoupper(substr(md5(uniqid('', true)), 0, 6));
                for ($i = 0; $i < $count; $i++) {
                    try { $code = strtoupper(bin2hex(random_bytes(8))); }
                    catch (\Exception $e) { $code = strtoupper(md5(uniqid((string)mt_rand(), true))); }
                    $code = substr($code, 0, 16);
                    Db::name('apptvhome_card')->insert(array(
                        'batch_no' => $batch, 'remark' => $remark, 'code' => $code, 'card_type' => $type, 'days' => $days,
                        'max_uses' => $maxUses, 'used_count' => 0, 'per_user_limit' => $perUser,
                        'valid_from' => time(), 'valid_until' => $validDays > 0 ? time() + $validDays * 86400 : 0,
                        'status' => 1, 'created_at' => time()
                    ));
                    $generated[] = $code;
                }
                $message = '成功生成 '.count($generated).' 张卡密，批次号：'.$batch;
            }
        }
        $perPage = 20;
        $cardTotal = intval(Db::name('apptvhome_card')->count());
        $cardPages = max(1,intval(ceil($cardTotal / $perPage)));
        $cardPage = max(1,min($cardPages,intval($this->request->get('card_page',1))));
        $cards = Db::name('apptvhome_card')->order('id desc')->limit(($cardPage-1)*$perPage,$perPage)->select();
        $redeemTotal = intval(Db::name('apptvhome_redeem')->count());
        $redeemPages = max(1,intval(ceil($redeemTotal / $perPage)));
        $redeemPage = max(1,min($redeemPages,intval($this->request->get('redeem_page',1))));
        $redeems = Db::name('apptvhome_redeem')->order('id desc')->limit(($redeemPage-1)*$perPage,$perPage)->select();
        if (is_object($redeems) && method_exists($redeems, 'toArray')) $redeems = $redeems->toArray();
        if (!is_array($redeems)) $redeems = array();
        // Resolve all redeemer accounts in one query; avoid by-reference iteration over a temporary expression.
        $redeemUserIds = array();
        foreach ($redeems as $redeemRow) {
            $redeemUserId = intval(isset($redeemRow['user_id']) ? $redeemRow['user_id'] : 0);
            if ($redeemUserId > 0) $redeemUserIds[] = $redeemUserId;
        }
        $redeemUserMap = array();
        if ($redeemUserIds) {
            $redeemUsers = Db::name('user')->where('user_id','in',array_values(array_unique($redeemUserIds)))
                ->field('user_id,user_name,user_email')->select();
            foreach ($redeemUsers ?: array() as $redeemUser) {
                $redeemUserMap[intval($redeemUser['user_id'])] = $redeemUser;
            }
        }
        foreach ($redeems as &$redeem) {
            $redeemUserId = intval(isset($redeem['user_id']) ? $redeem['user_id'] : 0);
            $redeemUser = isset($redeemUserMap[$redeemUserId]) ? $redeemUserMap[$redeemUserId] : false;
            $redeem['user_name'] = $redeemUser ? $redeemUser['user_name'] : '账号不存在';
            $redeem['user_email'] = $redeemUser ? $redeemUser['user_email'] : '';
        }
        unset($redeem);
        return $this->fetch('admin/cards', array(
            'cards' => $cards ?: array(), 'redeems' => $redeems ?: array(),
            'generated' => $generated, 'message' => $message,
            'card_page'=>$cardPage,'card_pages'=>$cardPages,'card_total'=>$cardTotal,
            'redeem_page'=>$redeemPage,'redeem_pages'=>$redeemPages,'redeem_total'=>$redeemTotal
        ));
    }


    public function announcements()
    {
        $message = '';
        if ($this->request->isPost()) {
            $action = $this->request->post('action', 'save');
            $id = intval($this->request->post('id', 0));
            if ($action === 'delete') {
                if ($id > 0) Db::name('apptvhome_notice')->where('id',$id)->delete();
                $message = '公告已删除。';
            } else {
                $title = trim((string)$this->request->post('title',''));
                $content = trim((string)$this->request->post('content',''));
                if ($title === '' || $content === '') $message = '公告标题和内容不能为空。';
                elseif ($id > 0 && !Db::name('apptvhome_notice')->where('id',$id)->find()) $message = '要编辑的公告不存在，可能已被删除。';
                else {
                    $noticeType = (string)$this->request->post('notice_type','normal');
                    $audience = (string)$this->request->post('audience','all');
                    if (!in_array($noticeType,array('normal','important','activity','maintenance','card'),true)) $noticeType = 'normal';
                    if (!in_array($audience,array('all','nonmember','experience','vip'),true)) $audience = 'all';
                    $startInput = str_replace('T',' ',trim((string)$this->request->post('start_at','')));
                    $endInput = str_replace('T',' ',trim((string)$this->request->post('end_at','')));
                    $startAt = $startInput !== '' ? strtotime($startInput) : 0;
                    $permanent = (string)$this->request->post('expiry_mode','permanent') === 'permanent';
                    $endAt = $permanent || $endInput === '' ? 0 : (strtotime($endInput) ?: 0);
                    $forcePopup = intval($this->request->post('force_popup',0)) === 1 ? 1 : 0;
                    $popupInterval = max(0,min(2592000,intval($this->request->post('popup_interval',0))));
                    $cardCode = $noticeType === 'card' ? trim((string)$this->request->post('card_code','')) : '';
                    if ($noticeType === 'card' && $cardCode === '') $message = '卡密公告必须填写独立的卡密内容。';
                    else {
                    $data = array(
                        'title' => $title, 'content' => $content, 'card_code' => $cardCode,
                        'notice_type' => $noticeType, 'audience' => $audience,
                        'home_display' => intval($this->request->post('home_display',0)) === 1 ? 1 : 0,
                        'is_top' => intval($this->request->post('is_top',0)) ? 1 : 0,
                        'force_popup' => $forcePopup, 'popup_interval' => $popupInterval,
                        'status' => intval($this->request->post('status',1)) ? 1 : 0,
                        'start_at' => $startAt ?: 0, 'end_at' => $endAt
                    );
                    if ($id > 0) {
                        $data['notice_version'] = Db::name('apptvhome_notice')->where('id',$id)->value('notice_version') + 1;
                        Db::name('apptvhome_notice')->where('id',$id)->update($data);
                    } else { $data['notice_version'] = 1; $data['created_at'] = time(); Db::name('apptvhome_notice')->insert($data); }
                    $message = $id > 0 ? '公告修改已保存。' : '公告已发布。';
                    }
                }
            }
        }
        $notices = Db::name('apptvhome_notice')->order('is_top desc,id desc')->limit(100)->select();
        $editId = intval($this->request->get('id',0));
        if ($this->request->isPost() && intval($this->request->post('id',0)) > 0 && $this->request->post('action','save') === 'save') {
            $editId = intval($this->request->post('id',0));
        }
        $editNotice = $editId > 0 ? Db::name('apptvhome_notice')->where('id',$editId)->find() : false;
        if ($editNotice) {
            $editNotice['start_at_input'] = intval($editNotice['start_at']) > 0 ? date('Y-m-d\\TH:i',intval($editNotice['start_at'])) : '';
            $editNotice['end_at_input'] = intval($editNotice['end_at']) > 0 ? date('Y-m-d\\TH:i',intval($editNotice['end_at'])) : '';
        }
        return $this->fetch('admin/announcements',array(
            'notices'=>$notices ?: array(),'message'=>$message,
            'edit_notice'=>$editNotice ?: array()
        ));
    }


    public function mailTest()
    {
        if (!$this->request->isPost()) return json(array('code'=>0,'msg'=>'请求方式不正确。'));
        $lastTestAt = intval(session('apptvhome_mail_test_at'));
        $remaining = 30 - (time() - $lastTestAt);
        if ($lastTestAt > 0 && $remaining > 0) return json(array('code'=>0,'msg'=>'测试邮件发送过于频繁，请 '.$remaining.' 秒后再试。'));
        $to = trim((string)$this->request->post('test_email',''));
        if (!filter_var($to,FILTER_VALIDATE_EMAIL)) return json(array('code'=>0,'msg'=>'请输入有效的收件邮箱地址。'));
        $purpose = trim((string)$this->request->post('purpose','registration'));
        if (!in_array($purpose,array('registration','bind','password_change','password_reset'),true)) $purpose = 'registration';
        $site = isset($GLOBALS['config']['site']) && is_array($GLOBALS['config']['site']) ? $GLOBALS['config']['site'] : array();
        $siteName = isset($site['site_name']) && trim((string)$site['site_name']) !== '' ? trim((string)$site['site_name']) : 'YSMao';
        if (!isset($GLOBALS['config']['email']) || !is_array($GLOBALS['config']['email']) || empty($GLOBALS['config']['email']['type'])) {
            return json(array('code'=>0,'msg'=>'AppleCMS 原生邮件服务尚未配置，请先到系统邮件发送配置中完成设置。'));
        }
        try {
            \think\View::instance()->assign(array(
                'username'=>'邮件测试用户','email'=>$to,'code'=>'TEST-482916',
                'time'=>isset($GLOBALS['config']['email']['time']) ? intval($GLOBALS['config']['email']['time']) : 5,
                'site_name'=>$siteName
            ));
            $subject = \addons\apptvhome\controller\MailTemplate::subject($purpose) . '（测试）';
            $body = \think\View::instance()->display(\addons\apptvhome\controller\MailTemplate::body($purpose));
            if (!function_exists('mac_send_mail')) throw new \RuntimeException('AppleCMS 原生邮件发送函数 mac_send_mail 不存在。');
            $result = mac_send_mail($to,$subject,$body);
            if (is_array($result) && isset($result['code']) && intval($result['code']) === 1) {
                session('apptvhome_mail_test_at',time());
                \think\Log::record('apptvhome fixed-style mail test sent; purpose='.$purpose.'; recipient_hash='.hash('sha256',strtolower($to)),'notice');
                return json(array('code'=>1,'msg'=>'测试邮件已提交发送，请检查收件箱及垃圾邮件。'));
            }
            $error = is_array($result) && isset($result['msg']) ? (string)$result['msg'] : '邮件服务未返回成功状态。';
            \think\Log::record('apptvhome fixed-style mail test failed; purpose='.$purpose.'; recipient_hash='.hash('sha256',strtolower($to)).'; error='.$error,'error');
            return json(array('code'=>0,'msg'=>'发送失败：'.$error));
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome fixed-style mail test exception: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'发送测试邮件时发生异常，请查看 AppleCMS 后台日志。'));
        }
    }

    public function mail()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $message = '';
        if ($this->request->isPost()) {
            $values = array(
                'password_change_verify_mode'=>$this->request->post('password_change_verify_mode','old') === 'email' ? 'email' : 'old',
                'password_reset_enabled'=>intval($this->request->post('password_reset_enabled',1)) ? 1 : 0,
                'mail_brand_name'=>substr(trim((string)$this->request->post('mail_brand_name','YSMao')),0,120),
                'mail_header_title'=>substr(trim((string)$this->request->post('mail_header_title','ACCOUNT SECURITY')),0,180),
                'email_send_interval'=>max(0,min(3600,intval($this->request->post('email_send_interval',60)))),
                'password_change_account_daily_limit'=>max(0,min(10000,intval($this->request->post('password_change_account_daily_limit',5)))),
                'password_change_ip_daily_limit'=>max(0,min(10000,intval($this->request->post('password_change_ip_daily_limit',10)))),
                'password_reset_account_daily_limit'=>max(0,min(10000,intval($this->request->post('password_reset_account_daily_limit',5)))),
                'password_reset_ip_daily_limit'=>max(0,min(10000,intval($this->request->post('password_reset_ip_daily_limit',10))))
            );
            $schema = include ADDON_PATH . 'apptvhome' . DS . 'config.php';
            foreach ($schema as &$item) {
                if (!isset($item['name'])) continue;
                $name = $item['name'];
                if (array_key_exists($name,$values)) $item['value'] = $values[$name];
                elseif (array_key_exists($name,$cfg)) $item['value'] = $cfg[$name];
            }
            unset($item);
            if (function_exists('set_addon_fullconfig') && set_addon_fullconfig('apptvhome',$schema)) {
                $cfg = array_merge($cfg,$values);
                $message = '邮件设置已保存。邮件样式由插件固定管理，不再提供后台编辑。';
            } else {
                $message = '保存失败，请检查插件配置写入权限。';
            }
        }
        $cfg = array_merge(array('password_change_verify_mode'=>'old','password_reset_enabled'=>1,'mail_brand_name'=>'YSMao','mail_header_title'=>'ACCOUNT SECURITY','email_send_interval'=>60,'password_change_account_daily_limit'=>5,'password_change_ip_daily_limit'=>10,'password_reset_account_daily_limit'=>5,'password_reset_ip_daily_limit'=>10),$cfg);
        return $this->fetch('admin/mail',array('cfg'=>$cfg,'message'=>$message));
    }


    public function settings()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $message = '';
        if ($this->request->isPost()) {
            $values = array(
                'app_registration_enabled' => intval($this->request->post('app_registration_enabled',0)) ? 1 : 0,
                'registration_email_enabled' => intval($this->request->post('registration_email_enabled',1)) ? 1 : 0,
                'registration_username_enabled' => intval($this->request->post('registration_username_enabled',0)) ? 1 : 0,
                'search_interval_seconds' => max(0,min(3600,intval($this->request->post('search_interval_seconds',5)))),
                'registration_gift_enabled' => intval($this->request->post('registration_gift_enabled',0)) ? 1 : 0,
                'registration_gift_days' => max(1,min(365,intval($this->request->post('registration_gift_days',3)))),
                'registration_gift_type' => $this->request->post('registration_gift_type','experience') === 'vip' ? 'vip' : 'experience',
                'max_accounts_per_device' => max(0,min(100,intval($this->request->post('max_accounts_per_device',1)))),
                'registration_ip_daily_limit' => max(0,min(1000,intval($this->request->post('registration_ip_daily_limit',20)))),
                'allow_nonmember_play' => intval($this->request->post('allow_nonmember_play',0)) ? 1 : 0,
                'allow_nonmember_download' => intval($this->request->post('allow_nonmember_download',0)) ? 1 : 0,
                'allow_nonmember_cast' => intval($this->request->post('allow_nonmember_cast',0)) ? 1 : 0,
                'allow_experience_play' => intval($this->request->post('allow_experience_play',0)) ? 1 : 0,
                'allow_experience_download' => intval($this->request->post('allow_experience_download',0)) ? 1 : 0,
                'allow_experience_cast' => intval($this->request->post('allow_experience_cast',0)) ? 1 : 0,
                'max_concurrent_sessions' => max(0,min(100,intval($this->request->post('max_concurrent_sessions',2))))
            );
            $schema = include ADDON_PATH . 'apptvhome' . DS . 'config.php';
            foreach ($schema as &$item) {
                if (!isset($item['name'])) continue;
                $name = $item['name'];
                if (array_key_exists($name,$values)) $item['value'] = $values[$name];
                elseif (array_key_exists($name,$cfg)) $item['value'] = $cfg[$name];
            }
            unset($item);
            if (function_exists('set_addon_fullconfig') && set_addon_fullconfig('apptvhome',$schema)) {
                $cfg = array_merge($cfg,$values); $message = '注册与功能权限设置已保存。';
            } else $message = '保存失败，请检查插件配置写入权限。';
        }
        $defaults = array(
            'app_registration_enabled'=>1,'registration_email_enabled'=>1,'registration_username_enabled'=>0,'registration_gift_enabled'=>0,'registration_gift_days'=>3,
            'registration_gift_type'=>'experience','max_accounts_per_device'=>1,'registration_ip_daily_limit'=>20,'search_interval_seconds'=>5,
            'allow_nonmember_play'=>1,'allow_nonmember_download'=>0,'allow_nonmember_cast'=>1,
            'allow_experience_play'=>1,'allow_experience_download'=>0,'allow_experience_cast'=>isset($cfg['allow_experience_cast']) ? intval($cfg['allow_experience_cast']) : (isset($cfg['allow_nonmember_cast']) ? intval($cfg['allow_nonmember_cast']) : 1),'max_concurrent_sessions'=>2
        );
        return $this->fetch('admin/settings',array('cfg'=>array_merge($defaults,$cfg),'message'=>$message));
    }


    public function stats()
    {
        Schema::ensure();
        $range = (string)$this->request->get('range','7');
        if (!in_array($range,array('7','30','90','all'),true)) $range = '7';
        $now = time();
        $today = date('Y-m-d',$now);
        $days = $range === 'all' ? 365 : intval($range);
        $startDay = date('Y-m-d',$now-($days-1)*86400);
        $startAt = strtotime($startDay.' 00:00:00');
        $queryStartDay = $range === 'all' ? '1970-01-01' : $startDay;
        $queryStartAt = $range === 'all' ? 0 : $startAt;
        $eventStartAt = max($queryStartAt,$now-90*86400);
        $endAt = $now;
        $message = '';
        $stats = array(
            'users_total'=>0,'users_new'=>0,'active_users'=>0,
            'vip_active'=>0,'experience_active'=>0,'vip_expired'=>0,'experience_expired'=>0,
            'play_count'=>0,'play_errors'=>0,'play_users'=>0,'ad_impressions'=>0,'ad_clicks'=>0,
            'cards_total'=>0,'cards_used'=>0,'cards_unused'=>0,'cards_expired'=>0,
            'redeem_vip'=>0,'redeem_experience'=>0
        );
        $dailyRows = array();
        $topMovies = array();
        $sourceRows = array();
        $adRows = array();
        $trend = array();
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $prefix = preg_replace('/[^a-zA-Z0-9_]/','',$prefix);
        try {
            $stats['users_total'] = intval(Db::name('user')->count());
            $stats['users_new'] = intval(Db::name('apptvhome_registration')->where('created_at','between',array($queryStartAt,$endAt))->count());
            $activeUserRows = Db::query("SELECT COUNT(DISTINCT user_id) AS total FROM ".$prefix."apptvhome_stat_event WHERE event_type='active' AND created_at>=".$eventStartAt." AND created_at<=".$endAt);
            $stats['active_users'] = intval(isset($activeUserRows[0]['total']) ? $activeUserRows[0]['total'] : 0);
            $stats['play_count'] = intval(Db::name('apptvhome_stat_daily')->where('event_type','play_start')->where('stat_day','between',array($queryStartDay,$today))->sum('event_count'));
            $stats['play_errors'] = intval(Db::name('apptvhome_stat_daily')->where('event_type','play_error')->where('stat_day','between',array($queryStartDay,$today))->sum('event_count'));
            $stats['ad_impressions'] = intval(Db::name('apptvhome_stat_daily')->where('event_type','ad_impression')->where('stat_day','between',array($queryStartDay,$today))->sum('event_count'));
            $stats['ad_clicks'] = intval(Db::name('apptvhome_stat_daily')->where('event_type','ad_click')->where('stat_day','between',array($queryStartDay,$today))->sum('event_count'));
            $stats['vip_active'] = intval(Db::name('user')->where('user_end_time','>',$now)->where('group_id','>',2)->count());
            $stats['experience_active'] = intval(Db::name('apptvhome_member')->where('experience_expires_at','>',$now)->count());
            $stats['vip_expired'] = intval(Db::name('apptvhome_member')->where('vip_expires_at','>',0)->where('vip_expires_at','<=',$now)->count());
            $stats['experience_expired'] = intval(Db::name('apptvhome_member')->where('experience_expires_at','>',0)->where('experience_expires_at','<=',$now)->count());
            $stats['cards_total'] = intval(Db::name('apptvhome_card')->count());
            $stats['cards_used'] = intval(Db::name('apptvhome_card')->where('used_count','>',0)->count());
            $stats['cards_unused'] = intval(Db::name('apptvhome_card')->where('used_count',0)->where('status',1)->count());
            $stats['cards_expired'] = intval(Db::name('apptvhome_card')->where('valid_until','>',0)->where('valid_until','<=',$now)->count());
            $stats['redeem_vip'] = intval(Db::name('apptvhome_redeem')->where('card_type','vip')->where('created_at','between',array($queryStartAt,$endAt))->count());
            $stats['redeem_experience'] = intval(Db::name('apptvhome_redeem')->where('card_type','experience')->where('created_at','between',array($queryStartAt,$endAt))->count());
            $playUserRows = Db::query("SELECT COUNT(DISTINCT user_id) AS total FROM ".$prefix."apptvhome_stat_event WHERE event_type='play_start' AND created_at>=".$eventStartAt." AND created_at<=".$endAt);
            $stats['play_users'] = intval(isset($playUserRows[0]['total']) ? $playUserRows[0]['total'] : 0);
            $trendDays = 14;
            $trendStartDay = date('Y-m-d',$now-($trendDays-1)*86400);
            $dailyRows = Db::name('apptvhome_stat_daily')->where('stat_day','between',array($trendStartDay,$today))
                ->where('event_type','in',array('active','play_start','play_error','ad_impression','ad_click'))->select();
            if (is_object($dailyRows) && method_exists($dailyRows,'toArray')) $dailyRows = $dailyRows->toArray();
            if (!is_array($dailyRows)) $dailyRows = array();
            $topMovies = Db::query("SELECT e.vod_id,COUNT(*) AS total,MAX(v.vod_name) AS vod_name FROM ".$prefix."apptvhome_stat_event e LEFT JOIN ".$prefix."vod v ON v.vod_id=e.vod_id WHERE e.event_type='play_start' AND e.created_at>=".$eventStartAt." AND e.created_at<=".$endAt." GROUP BY e.vod_id ORDER BY total DESC LIMIT 20");
            $sourceRows = Db::query("SELECT source,COUNT(*) AS total FROM ".$prefix."apptvhome_stat_event WHERE event_type='play_start' AND source<>'' AND created_at>=".$eventStartAt." AND created_at<=".$endAt." GROUP BY source ORDER BY total DESC LIMIT 20");
            $adRows = Db::name('apptvhome_stat_daily')->where('event_type','in',array('ad_impression','ad_click'))
                ->where('stat_day','between',array($queryStartDay,$today))->group('event_type,dimension')->field('event_type,dimension,SUM(event_count) AS total')->select();
            if (is_object($adRows) && method_exists($adRows,'toArray')) $adRows = $adRows->toArray();
            if (!is_array($adRows)) $adRows = array();
            $adSummary = array();
            foreach ($adRows as $adRow) {
                $slotName = (string)$adRow['dimension'];
                if (!isset($adSummary[$slotName])) $adSummary[$slotName] = array('slot'=>$slotName,'impressions'=>0,'clicks'=>0,'ctr'=>0);
                if ($adRow['event_type'] === 'ad_impression') $adSummary[$slotName]['impressions'] = intval($adRow['total']);
                if ($adRow['event_type'] === 'ad_click') $adSummary[$slotName]['clicks'] = intval($adRow['total']);
            }
            foreach ($adSummary as &$adItem) {
                $adItem['ctr'] = $adItem['impressions'] > 0 ? round($adItem['clicks'] * 100 / $adItem['impressions'],2) : 0;
            }
            unset($adItem);
            $slotLabels = array('splash'=>'启动页广告','popup'=>'弹窗广告','preroll'=>'前贴片广告','pause'=>'暂停广告','home_banner'=>'首页横幅广告','home_feed'=>'首页信息流广告','detail_banner'=>'详情页横幅广告');
            foreach ($adSummary as &$adItem) {
                $adItem['slot_label'] = isset($slotLabels[$adItem['slot']]) ? $slotLabels[$adItem['slot']] : $adItem['slot'];
            }
            unset($adItem);
            $adRows = array_values($adSummary);
            $trendStartAt = strtotime($trendStartDay.' 00:00:00');
            $registrationRows = Db::query("SELECT DATE_FORMAT(FROM_UNIXTIME(created_at),'%Y-%m-%d') AS stat_day,COUNT(*) AS total FROM ".$prefix."apptvhome_registration WHERE created_at>=".$trendStartAt." AND created_at<=".$endAt." GROUP BY stat_day");
            $registrationMap = array();
            foreach ($registrationRows ?: array() as $registrationRow) {
                $registrationMap[$registrationRow['stat_day']] = intval($registrationRow['total']);
            }
            $trendMap = array();
            foreach ($dailyRows as $row) {
                $key = $row['stat_day'].'|'.$row['event_type'];
                $trendMap[$key] = (isset($trendMap[$key]) ? $trendMap[$key] : 0) + intval($row['event_count']);
            }
            for ($i=0;$i<$trendDays;$i++) {
                $day = date('Y-m-d',$startAt+$i*86400);
                $trend[] = array(
                    'day'=>substr($day,5),
                    'new_users'=>isset($registrationMap[$day])?$registrationMap[$day]:0,
                    'active'=>isset($trendMap[$day.'|active'])?$trendMap[$day.'|active']:0,
                    'plays'=>isset($trendMap[$day.'|play_start'])?$trendMap[$day.'|play_start']:0,
                    'impressions'=>isset($trendMap[$day.'|ad_impression'])?$trendMap[$day.'|ad_impression']:0
                );
            }
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome statistics: '.$e->getMessage(),'error');
            $message = '部分统计数据暂时无法读取，请检查插件数据表。';
        }
        if ((string)$this->request->get('export','') === 'csv') {
            if (!headers_sent()) {
                header('Content-Type: text/csv; charset=utf-8');
                header('Content-Disposition: attachment; filename="apptvhome-statistics.csv"');
                header('Cache-Control: no-store');
            }
            $output = fopen('php://output','w');
            fwrite($output,chr(239).chr(187).chr(191));
            fputcsv($output,array('日期','新增用户','活跃用户','播放次数','广告展示'));
            foreach ($trend as $row) fputcsv($output,array($row['day'],$row['new_users'],$row['active'],$row['plays'],$row['impressions']));
            fclose($output);
            exit;
        }
        return $this->fetch('admin/stats',array(
            'stats'=>$stats,'range'=>$range,'message'=>$message,'trend'=>$trend,'active_label'=>$range === 'all' ? '近90天活跃用户（去重）' : '所选时间活跃用户（去重）',
            'top_movies'=>is_array($topMovies)?$topMovies:array(),
            'source_rows'=>is_array($sourceRows)?$sourceRows:array(),
            'ad_rows'=>$adRows
        ));
    }

    public function devices()
    {
        Schema::ensure();
        $message = '';
        if ($this->request->isPost()) {
            $id = intval($this->request->post('id',0));
            $action = $this->request->post('action','disable');
            if ($action === 'enable') {
                Db::name('apptvhome_device')->where('id',$id)->update(array('status'=>1));
                $message = '设备已从注册黑名单恢复。';
            } else {
                Db::name('apptvhome_device')->where('id',$id)->update(array('status'=>0));
                $message = '设备已加入注册黑名单。';
            }
        }
        $rows = Db::name('apptvhome_device')->order('last_seen desc')->order('id desc')->limit(50)->select();
        if (!is_array($rows)) $rows = array();
        foreach ($rows as &$row) {
            if (is_object($row) && method_exists($row,'toArray')) $row = $row->toArray();
            $uid = isset($row['user_id']) ? intval($row['user_id']) : 0;
            $user = $uid > 0 ? Db::name('user')->where('user_id',$uid)->field('user_id,user_name,user_email')->find() : false;
            if (is_object($user) && method_exists($user,'toArray')) $user = $user->toArray();
            $row['user_id'] = $uid;
            $row['user_name'] = is_array($user) && isset($user['user_name']) ? (string)$user['user_name'] : '账号不存在';
            $row['user_email'] = is_array($user) && isset($user['user_email']) ? (string)$user['user_email'] : '';
            $row['first_seen_text'] = intval($row['first_seen']) > 0 ? date('Y-m-d H:i:s',intval($row['first_seen'])) : '无记录';
            $row['last_active_text'] = intval(isset($row['last_seen']) ? $row['last_seen'] : 0) > 0 ? date('Y-m-d H:i:s',intval($row['last_seen'])) : '无记录';
        }
        unset($row);
        return $this->fetch('admin/devices',array('devices'=>$rows ?: array(),'message'=>$message));
    }


    public function emailDiagnostics()
    {
        Schema::ensure();
        $message = '';
        if ($this->request->isPost() && (string)$this->request->post('action','') === 'clear') {
            Db::name('apptvhome_email_diagnostic')->where('id','>',0)->delete();
            $message = '邮件诊断记录已清空。';
        }
        $rows = Db::name('apptvhome_email_diagnostic')->order('id desc')->limit(100)->select();
        if (is_object($rows) && method_exists($rows,'toArray')) $rows = $rows->toArray();
        if (!is_array($rows)) $rows = array();
        $labels = array('registration'=>'邮箱注册','email_bind'=>'绑定邮箱','password_change'=>'修改密码','password_reset'=>'找回密码');
        foreach ($rows as &$row) {
            $type = isset($row['event_type']) ? (string)$row['event_type'] : '';
            $row['event_label'] = isset($labels[$type]) ? $labels[$type] : $type;
            $row['created_text'] = !empty($row['created_at']) ? date('Y-m-d H:i:s',intval($row['created_at'])) : '未知时间';
            $code = isset($row['result_code']) ? $row['result_code'] : null;
            $row['status_text'] = $row['exception'] !== '' ? '发生异常' : ($code === null ? '无返回码' : (intval($code) === 1 ? '原生返回成功' : '原生返回失败'));
        }
        unset($row);
        return $this->fetch('admin/email_diagnostics',array('rows'=>$rows,'message'=>$message));
    }

}
