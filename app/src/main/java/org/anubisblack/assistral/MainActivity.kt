package org.anubisblack.assistral

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.anubisblack.assistral.ui.cabin.CabinScreen
import org.anubisblack.assistral.ui.theme.AnubisTheme
import org.anubisblack.assistral.util.AuditExporter
import org.anubisblack.assistral.vm.CabinViewModel
import org.anubisblack.assistral.voice.STT

class MainActivity : FragmentActivity() {

    var cabinVm: CabinViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AnubisTheme {
                val vm: CabinViewModel = viewModel()
                cabinVm = vm
                CabinScreen(vm)
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            STT.REQUEST_CODE -> cabinVm?.onVoiceResult(STT.extract(data))
            AuditExporter.REQUEST_CODE -> {
                if (resultCode == RESULT_OK && data?.data != null) {
                    val json = (application as AssistralApp).audit.exportJson()
                    val ok = AuditExporter.writeAudit(this, data.data!!, json)
                    cabinVm?.log(if (ok) "auditoría exportada a JSON" else "fallo al escribir el JSON")
                } else {
                    cabinVm?.log("export cancelado")
                }
            }
        }
    }
}
