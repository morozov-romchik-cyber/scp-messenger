package com.scp.messenger
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject

internal data class PublicProfile(val name:String,val description:String,val bitmap:ImageBitmap?,val showcase:Showcase=Showcase()) {
    companion object {
        fun parse(json:JSONObject,expectedUsername:String):PublicProfile {
            require(json.getString("username").equals(expectedUsername,true))
            val name=json.getString("name")
            val description=json.getString("description")
            require(name.isNotBlank() && name.length<=48 && name.none{it.isISOControl()})
            require(description.length<=300 && description.none{it.isISOControl() && it!='\n'})
            val encoded=json.optString("avatar")
            require(encoded.length<=120000)
            val bitmap=if(encoded.isEmpty()) null else {
                val bytes=Base64.decode(encoded,Base64.NO_WRAP)
                val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
                require(options.outWidth in 1..192 && options.outHeight in 1..192)
                BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
            }
            return PublicProfile(name,description,bitmap,Showcase.parse(json.optJSONObject("showcase")?:JSONObject()))
        }
    }
}

