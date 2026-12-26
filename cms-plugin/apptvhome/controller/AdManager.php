<?php
namespace addons\apptvhome\controller;

/**
 * AppleTV advertisement administration and media lifecycle.
 * Kept separate from the general admin controller to isolate ad concerns.
 */
trait AdManager
{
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
}
