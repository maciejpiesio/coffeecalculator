@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.R
import app.coffeecalc.domain.*
import app.coffeecalc.feedback.rememberFeedback
import java.util.UUID

@Composable
fun BeanChoices(beans: List<Bean>, selectedId: String?, onPick: (Bean) -> Unit) {
    val available = unfinishedBeans(beans)
    if (available.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        available.forEach { bean ->
            FilterChip(selected = selectedId == bean.id, onClick = { onPick(bean) }, label = { Text(bean.name) }, modifier = Modifier.heightIn(min = Swiss.hit))
        }
    }
}

@Composable
fun BeansSection(state: AppState) {
    val fb = rememberFeedback()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(stringResource(R.string.beans))
        if (state.beans.isEmpty() && !adding) Text(stringResource(R.string.beans_empty), style = Swiss.body)
        state.beans.forEach { bean ->
            Text(bean.name + if (bean.finished == true) " · ${stringResource(R.string.bean_finished)}" else "", style = Swiss.row)
            if (editing == bean.id) BeanForm(bean, { if (state.saveBean(it)) { editing = null; fb(FeedbackEvent.SAVE); true } else false }, { editing = null })
            else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { editing = bean.id }) { Text(stringResource(R.string.bean_edit)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                        if (state.saveBean(bean.copy(finished = bean.finished != true))) fb(FeedbackEvent.SAVE) else failed = true
                    }) { Text(stringResource(if (bean.finished == true) R.string.bean_reopen else R.string.bean_finish)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { deleting = bean.id }) { Text(stringResource(R.string.delete)) }
                }
            }
            if (deleting == bean.id) {
                Text(stringResource(R.string.bean_delete_q), style = Swiss.body)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                        if (state.deleteBean(bean.id)) { deleting = null; fb(FeedbackEvent.SAVE) } else failed = true
                    }) { Text(stringResource(R.string.delete)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { deleting = null }) { Text(stringResource(R.string.close)) }
                }
            }
            Hair()
        }
        if (adding) {
            val id = rememberSaveable { "bean-${UUID.randomUUID()}" }
            BeanForm(Bean(id, ""), { if (state.saveBean(it)) { adding = false; fb(FeedbackEvent.SAVE); true } else false }, { adding = false })
        } else TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { adding = true }) { Text(stringResource(R.string.bean_add)) }
        if (failed) Text(stringResource(R.string.journal_write_failed), color = LocalSwiss.current.accent)
        Rule()
    }
}

@Composable
private fun BeanForm(bean: Bean, onSave: (Bean) -> Boolean, onClose: () -> Unit) {
    var name by rememberSaveable(bean.id) { mutableStateOf(bean.name) }
    var roaster by rememberSaveable(bean.id) { mutableStateOf(bean.roaster.orEmpty()) }
    var roast by rememberSaveable(bean.id) { mutableStateOf(bean.roast) }
    var date by rememberSaveable(bean.id) { mutableStateOf(bean.roastedOn.orEmpty()) }
    var origin by rememberSaveable(bean.id) { mutableStateOf(bean.origin.orEmpty()) }
    var process by rememberSaveable(bean.id) { mutableStateOf(bean.process.orEmpty()) }
    var failed by remember { mutableStateOf(false) }
    val draft = bean.copy(name = name.trim(), roaster = roaster.takeIf { it.isNotBlank() }, roast = roast,
        roastedOn = date.takeIf { it.isNotBlank() }, origin = origin.takeIf { it.isNotBlank() }, process = process.takeIf { it.isNotBlank() })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.bean_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(roaster, { roaster = it }, label = { Text(stringResource(R.string.bean_roaster)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Label(stringResource(R.string.bean_roast))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("light" to R.string.bean_light, "medium" to R.string.bean_medium, "dark" to R.string.bean_dark).forEach { (value, label) ->
                FilterChip(selected = roast == value, onClick = { roast = if (roast == value) null else value }, label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = Swiss.hit))
            }
        }
        OutlinedTextField(date, { date = it }, label = { Text(stringResource(R.string.bean_roasted_on)) }, singleLine = true,
            isError = date.isNotEmpty() && !validBean(draft.copy(name = "valid")), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(origin, { origin = it }, label = { Text(stringResource(R.string.bean_origin)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(process, { process = it }, label = { Text(stringResource(R.string.bean_process)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (failed) Text(stringResource(R.string.journal_write_failed), color = LocalSwiss.current.accent)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(shapes = ButtonDefaults.shapes(), enabled = validBean(draft), onClick = { failed = !onSave(draft) }) { Text(stringResource(R.string.bean_save)) }
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = onClose) { Text(stringResource(R.string.close)) }
        }
    }
}
