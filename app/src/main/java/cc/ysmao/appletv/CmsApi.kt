package cc.ysmao.appletv

import com.google.gson.annotations.SerializedName
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

data class CmsResponse(
    val code: Int = 0, val msg: String? = null, val page: Int = 1,
    val pagecount: Int = 1, val limit: Int = 20, val total: Int = 0,
    val list: List<Movie> = emptyList(),
    @SerializedName("class") val categories: List<MovieCategory> = emptyList()
)
data class Movie(
    @SerializedName("vod_id") val vodId: Int = 0,
    @SerializedName("vod_name") val vodName: String = "",
    @SerializedName("vod_pic") val vodPic: String? = null,
    @SerializedName("vod_remarks") val vodRemarks: String? = null,
    @SerializedName("type_id") val typeId: Int = 0,
    @SerializedName("type_name") val typeName: String? = null,
    @SerializedName("vod_en") val vodEn: String? = null,
    @SerializedName("vod_time") val vodTime: String? = null,
    @SerializedName("vod_play_from") val vodPlayFrom: String? = null,
    @SerializedName("vod_play_url") val vodPlayUrl: String? = null,
    @SerializedName("vod_content") val vodContent: String? = null,
    @SerializedName("vod_actor") val vodActor: String? = null,
    @SerializedName("vod_director") val vodDirector: String? = null,
    @SerializedName("vod_year") val vodYear: String? = null,
    @SerializedName("vod_area") val vodArea: String? = null,
    @SerializedName("vod_lang") val vodLang: String? = null,
    @SerializedName("vod_score") val vodScore: String? = null
)
data class MovieCategory(
    @SerializedName("type_id") val typeId: Int = 0,
    @SerializedName("type_pid") val typePid: Int = 0,
    @SerializedName("type_name") val typeName: String = ""
)
interface CmsApi {
    @GET("api.php/provide/vod/")
    suspend fun list(@Query("ac") action: String = "list", @Query("pg") page: Int = 1, @Query("pagesize") pageSize: Int = 60): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun search(@Query("ac") action: String = "detail", @Query("wd") keyword: String, @Query("pg") page: Int = 1): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun detail(@Query("ac") action: String = "detail", @Query("ids") ids: Int): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun detailByName(@Query("ac") action: String = "detail", @Query("wd") keyword: String): CmsResponse
}
object CmsClient {
    private const val BASE_URL = "https://ysmao.cc/"
    val api: CmsApi = Retrofit.Builder().baseUrl(BASE_URL)
        .addConverterFactory(GsonConverterFactory.create()).build().create(CmsApi::class.java)
}
