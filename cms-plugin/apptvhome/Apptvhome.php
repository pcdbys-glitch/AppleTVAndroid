<?php
namespace addons\apptvhome;

use think\Addons;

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
    }
}
