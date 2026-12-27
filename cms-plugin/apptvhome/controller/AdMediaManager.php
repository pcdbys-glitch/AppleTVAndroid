<?php
namespace addons\apptvhome\controller;

/** Isolated upload, storage and legacy-media migration for advertisement assets. */
trait AdMediaManager
{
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
            // Never follow links during migration; only copy regular legacy assets.
            if (is_link($old) || is_link($src) || !is_file($src) || is_link($target) || is_file($target)) continue;
            if (!is_dir($dest) && !@mkdir($dest, 0755, true) && !is_dir($dest)) continue;
            if (is_link($dest)) continue;
            $realDest = realpath($dest);
            if ($realDest === false || !is_writable($realDest)) continue;
            $sourceSize = @filesize($src);
            if ($sourceSize === false || $sourceSize < 1 || $sourceSize > 30 * 1024 * 1024) continue;
            try { $tmp = $target . '.migrate-' . bin2hex(random_bytes(6)); }
            catch (\Exception $e) { continue; }
            if (!@copy($src, $tmp)) { @unlink($tmp); continue; }
            $copiedSize = @filesize($tmp);
            if ($copiedSize !== $sourceSize || !@rename($tmp, $target)) {
                @unlink($tmp);
                continue;
            }
        }
    }

    /**
     * Remove only unreferenced files managed by this plugin.
     * Called after a successful config save; never scans other upload folders.
     */
    private function cleanupUnusedAdMedia($cfg)
    {
        if (!is_array($cfg)) return;
        $referenced = array();
        foreach (array('splash_image','splash_video','popup_ad_image','preroll_media_url','pause_ad_media_url','home_banner_image','home_feed_image','detail_banner_image') as $key) {
            $url = isset($cfg[$key]) ? trim((string)$cfg[$key]) : '';
            if ($url === '') continue;
            $path = parse_url($url, PHP_URL_PATH);
            if (!is_string($path) || !preg_match('~/uploads/apptv_ads/([a-f0-9]{40}\\.(?:jpg|png|webp|gif|mp4|webm))$~i', $path, $m)) continue;
            $referenced[strtolower($m[1])] = true;
        }

        $dir = $this->adMediaDirectory();
        if (!is_dir($dir) || is_link($dir)) return;
        $realDir = realpath($dir);
        if ($realDir === false) return;
        $items = @scandir($realDir);
        if (!is_array($items)) return;
        foreach ($items as $name) {
            if (!preg_match('/^[a-f0-9]{40}\\.(?:jpg|png|webp|gif|mp4|webm)$/i', $name)) continue;
            if (isset($referenced[strtolower($name)])) continue;
            $file = $realDir . DIRECTORY_SEPARATOR . $name;
            if (is_file($file) && !is_link($file)) @unlink($file);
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
        if (is_link($dir) || !is_dir($dir)) return $fail('广告上传目录无效');
        $realDir = realpath($dir);
        if ($realDir === false || !is_writable($realDir)) return $fail('广告上传目录不可写');
        try { $name = bin2hex(random_bytes(20)) . '.' . $ext; }
        catch (\Exception $e) { return $fail('无法生成文件名'); }
        $target = $realDir . DIRECTORY_SEPARATOR . $name;
        if (!move_uploaded_file($f['tmp_name'], $target)) return $fail('保存失败，请检查 uploads 目录权限');
        return json(array('url'=>$this->request->domain() . '/uploads/apptv_ads/' . $name));
    }
}
