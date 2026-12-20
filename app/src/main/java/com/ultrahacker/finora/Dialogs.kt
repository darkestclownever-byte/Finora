package com.ultrahacker.finora

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ultrahacker.finora.data.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException

@Composable
internal fun TransactionDialog(existing: TransactionEntity?, accounts: List<AccountEntity>, members: List<MemberEntity>, currentMember: MemberEntity?, categories: List<CategoryEntity>, onDismiss: () -> Unit, onSave: (TransactionEntity) -> Unit, hindi: Boolean) {
    var type by remember { mutableStateOf(existing?.type ?: "Expense") }
    var amount by remember { mutableStateOf(existing?.amount?.toString() ?: "") }
    var date by remember { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var category by remember { mutableStateOf(existing?.category ?: if(type=="Income")"Salary" else "Groceries") }
    var account by remember { mutableStateOf(existing?.accountId ?: accounts.firstOrNull()?.id ?: 0L) }
    var toAccount by remember { mutableStateOf(existing?.toAccountId ?: accounts.getOrNull(1)?.id ?: 0L) }
    var payer by remember(existing?.id, currentMember?.id) { mutableStateOf(currentMember?.id ?: 0L) }
    var scope by remember { mutableStateOf(existing?.scope ?: "Personal") }
    var splitMethod by remember { mutableStateOf(existing?.splitMethod ?: "Equal") }
    val savedSplits = remember(existing) { existing?.let { splitMap(it.beneficiarySplits) } ?: emptyMap() }
    val selected = remember(existing?.id, currentMember?.id) { mutableStateListOf<Long>().apply { if(savedSplits.isNotEmpty()) addAll(savedSplits.keys) else currentMember?.let { add(it.id) } } }
    var splitValues by remember { mutableStateOf(if(savedSplits.isNotEmpty()) { if(existing?.splitMethod=="Percentage"&&existing.amount>0) savedSplits.values.joinToString(",") { (it/existing.amount*100.0).toString() } else savedSplits.values.joinToString(",") } else "") }
    var error by remember { mutableStateOf("") }
    var receiptScanMessage by remember { mutableStateOf("") }
    var scanningReceipt by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scopeJob = rememberCoroutineScope()
    val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scopeJob.launch {
            scanningReceipt = true
            receiptScanMessage = "Reading receipt on this device…"
            try {
                val image = InputImage.fromFilePath(context, uri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val text = try { recognizer.process(image).await().text } finally { recognizer.close() }
                val extracted = extractReceiptFields(text)
                if (extracted.first != null) amount = extracted.first!!
                if (extracted.second != null) date = extracted.second!!
                receiptScanMessage = when {
                    extracted.first != null && extracted.second != null -> "Amount and date found. Please review before saving."
                    extracted.first != null -> "Amount found. Please review it and enter the date if needed."
                    extracted.second != null -> "Date found. Please review it and enter the amount if needed."
                    else -> "Could not find amount or date. You can enter them manually."
                }
            } catch (_: Exception) {
                receiptScanMessage = "Couldn't read that image. Try a clearer receipt or enter details manually."
            } finally {
                scanningReceipt = false
            }
        }
    }
    val catList = categories.filter { it.type == if(type=="Income") "Income" else "Expense" }.map { it.name }.ifEmpty { if(type=="Income") FinoraViewModel.incomeCategories else FinoraViewModel.expenseCategories }
    AlertDialog(onDismissRequest=onDismiss, modifier=Modifier.fillMaxWidth(), title={Row(verticalAlignment=Alignment.CenterVertically){Text(if(existing==null||existing.id==0L)"Add transaction" else "Edit transaction",Modifier.weight(1f),fontWeight=FontWeight.Bold);IconButton(onClick=onDismiss){Icon(Icons.Default.Close,"Close")}}},
        text={ Column(Modifier.fillMaxWidth().heightIn(max=560.dp).verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(11.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("Income","Expense","Transfer").forEach{FilterChip(selected=type==it,onClick={type=it;if(it=="Income")category="Salary" else if(it=="Expense")category="Groceries"},label={Text(it,fontSize=12.sp)})}}
            if(type!="Transfer") {
                OutlinedButton(onClick={receiptPicker.launch("image/*")}, enabled=!scanningReceipt, modifier=Modifier.fillMaxWidth()) {
                    Text(if(scanningReceipt) "Reading receipt…" else "Read receipt to fill details")
                }
                Text("Image is processed on this phone only; it is not uploaded or saved.",fontSize=11.sp,color=Color.Gray)
                if(receiptScanMessage.isNotBlank()) Text(receiptScanMessage,fontSize=12.sp,color=Color(0xFF56566B))
            }
            OutlinedTextField(amount,{amount=it.filter { c->c.isDigit()||c=='.' }},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Amount (₹) *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),shape=RoundedCornerShape(14.dp))
            if(type=="Transfer") OutlinedTextField(date,{date=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Date (YYYY-MM-DD) *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii),shape=RoundedCornerShape(14.dp))
            else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(date,{date=it},Modifier.weight(1f),singleLine=true,label={Text("Date (YYYY-MM-DD) *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii),shape=RoundedCornerShape(14.dp)); SelectField("Category",category,catList,{category=it},Modifier.weight(1f))}
            SelectField("Account / payment method",accounts.find{it.id==account}?.name ?: "Choose account",accounts.map{it.name},{ name -> account=accounts.find{it.name==name}?.id?:0L })
            if(type=="Transfer") SelectField("Transfer to account",accounts.firstOrNull{it.id==toAccount}?.name ?: "Choose destination",accounts.filter{it.id!=account}.map{it.name},{name->toAccount=accounts.find{it.name==name}?.id?:0L})
            Text("This entry is for you · ${currentMember?.name ?: "Loading profile…"}",fontSize=12.sp,color=Color.Gray)
            if(type!="Transfer") {
                Row(verticalAlignment=Alignment.CenterVertically){Text("Who was it for?",Modifier.weight(1f),fontWeight=FontWeight.SemiBold,fontSize=13.sp);FilterChip(selected=scope=="Personal",onClick={scope="Personal";selected.clear();if(payer>0)selected.add(payer)},label={Text("Personal")});Spacer(Modifier.width(5.dp));FilterChip(selected=scope=="Shared",onClick={scope="Shared";if(selected.size<2)members.filter{it.id!=payer}.firstOrNull()?.let{selected.add(it.id)}},label={Text("Shared")})}
                if(scope=="Shared") {
                    if(members.isEmpty()) Text("Add family profiles in the Family tab first.",color=Color(0xFFD45A61),fontSize=12.sp)
                    members.forEach{m->Row(Modifier.fillMaxWidth().clickable{if(selected.contains(m.id))selected.remove(m.id)else selected.add(m.id)},verticalAlignment=Alignment.CenterVertically){Checkbox(checked=selected.contains(m.id),onCheckedChange={checked->if(checked){if(!selected.contains(m.id))selected.add(m.id)}else selected.remove(m.id)});Text(m.name,fontSize=13.sp)}}
                    SelectField("Split method",splitMethod,listOf("Equal","Percentage","Custom amount"),{splitMethod=it;splitValues=""})
                    if(splitMethod!="Equal") OutlinedTextField(splitValues,{splitValues=it},Modifier.fillMaxWidth(),label={Text(if(splitMethod=="Percentage")"Percentages in member order, comma separated" else "Amounts in member order, comma separated")},placeholder={Text(if(splitMethod=="Percentage")"50,50" else "500,500")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),shape=RoundedCornerShape(14.dp), supportingText={Text("Order: ${members.filter{selected.contains(it.id)}.joinToString { it.name }}")})
                    Text("${selected.size} members selected",color=Color.Gray,fontSize=11.sp)
                }
            }
            if(error.isNotBlank()) Text(error,color=Color(0xFFD43F4F),fontSize=12.sp)
        }}, confirmButton={ Button(onClick={
            val value=amount.toDoubleOrNull(); val parsed=runCatching{LocalDate.parse(date)}.getOrNull()
            if(value==null||value<=0) error="Enter an amount greater than zero."
            else if(parsed==null) error="Enter a valid date in YYYY-MM-DD format."
            else if(accounts.none{it.id==account}) error="Add or select a valid account."
            else if(type=="Transfer"&&(accounts.none{it.id==toAccount}||account==toAccount)) error="Choose two different accounts for this transfer."
            else if(currentMember==null || members.none{it.id==currentMember.id}) error="Your family profile is still loading. Please try again."
            else if(type!="Transfer" && scope=="Shared" && selected.isEmpty()) error="Select at least one beneficiary."
            else {
                val ids=if(type=="Transfer") emptyList() else if(scope=="Personal") listOf(payer) else selected.toList()
                val splitAmounts:List<Double> = when { ids.isEmpty()-> emptyList(); scope=="Personal" || splitMethod=="Equal" -> List(ids.size){ value/ids.size }; else -> splitValues.split(",").mapNotNull{it.trim().toDoubleOrNull()} }
                val invalid = when { ids.isEmpty()->false; scope=="Personal"||splitMethod=="Equal"->false; splitAmounts.size!=ids.size->true; splitMethod=="Percentage" && kotlin.math.abs(splitAmounts.sum()-100.0)>.01->true; splitMethod=="Custom amount" && kotlin.math.abs(splitAmounts.sum()-value)>.01->true; splitAmounts.any{it<0}->true; else->false }
                if(invalid) error=if(splitMethod=="Percentage")"Percentages must add up to 100." else "Split amounts must equal the transaction total."
                else {
                    val allocated=if(splitMethod=="Percentage"&&scope=="Shared")splitAmounts.map{value*it/100.0}else splitAmounts
                    val splits=ids.zip(allocated).joinToString(","){(id,amt)->"$id:$amt"}
                    onSave(TransactionEntity(id=existing?.id?:0,amount=value,date=date,type=type,category=if(type=="Transfer")"Transfer" else category,accountId=account,toAccountId=if(type=="Transfer")toAccount else 0,description=existing?.description.orEmpty(),payerMemberId=payer,beneficiarySplits=splits,scope=if(type=="Transfer")"Personal" else scope,splitMethod=splitMethod,note=existing?.note.orEmpty(),tags=existing?.tags.orEmpty(),receiptUri=existing?.receiptUri.orEmpty(),createdByUid=existing?.createdByUid.orEmpty()))
                }
            }
        },enabled=accounts.isNotEmpty()&&currentMember!=null){Text("Save transaction")} },dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

private fun extractReceiptFields(text: String): Pair<String?, String?> {
    val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
    val moneyPattern = Regex("""(?i)(?:₹|rs\.?|inr)?\s*(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""")
    fun amountsIn(line: String): List<Double> = moneyPattern.findAll(line).mapNotNull { match ->
        match.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 }
    }.toList()
    val totalLine = lines.lastOrNull { line ->
        Regex("(?i)grand\\s*total|net\\s*amount|amount\\s*due|total|to\\s*pay|payable").containsMatchIn(line)
    }
    val amount = totalLine?.let { amountsIn(it).lastOrNull() }
        ?: lines.asSequence()
            .filter { line -> Regex("(?i)₹|rs\\.?|inr|amount").containsMatchIn(line) }
            .flatMap { amountsIn(it).asSequence() }
            .lastOrNull()
        ?: lines.asSequence()
            .filterNot { line -> Regex("""(?i)date|time|invoice|receipt|gst|phone|mobile|\b\d{10}\b""").containsMatchIn(line) }
            .flatMap { amountsIn(it).asSequence() }
            .lastOrNull()
    val datePatterns = listOf(
        Regex("\\b(20\\d{2})[./-](\\d{1,2})[./-](\\d{1,2})\\b") to true,
        Regex("\\b(\\d{1,2})[./-](\\d{1,2})[./-](\\d{2,4})\\b") to false
    )
    var parsedDate: LocalDate? = null
    for ((pattern, yearFirst) in datePatterns) {
        val match = pattern.find(text) ?: continue
        val parts = match.groupValues.drop(1).mapNotNull(String::toIntOrNull)
        if (parts.size != 3) continue
        val year = if (yearFirst) parts[0] else if (parts[2] < 100) 2000 + parts[2] else parts[2]
        val month = if (yearFirst) parts[1] else parts[1]
        val day = if (yearFirst) parts[2] else parts[0]
        parsedDate = runCatching { LocalDate.of(year, month, day) }.getOrNull()
        if (parsedDate != null) break
    }
    return amount?.let { String.format(java.util.Locale.US, "%.2f", it) } to parsedDate?.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun SelectField(label:String,selected:String,options:List<String>,onSelect:(String)->Unit,modifier:Modifier=Modifier){
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=it},modifier=modifier) {
        OutlinedTextField(value=selected,onValueChange={},modifier=Modifier.menuAnchor().fillMaxWidth(),readOnly=true,singleLine=true,label={Text(label,fontSize=12.sp)},trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded=expanded)},shape=RoundedCornerShape(14.dp))
        ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            options.forEach { option -> DropdownMenuItem(text={Text(option)},onClick={onSelect(option);expanded=false}) }
        }
    }
}

@Composable internal fun MemberDialog(initialName:String="",onDismiss:()->Unit,onSave:(String)->Unit,hindi:Boolean){var name by remember(initialName){mutableStateOf(initialName)};AlertDialog(onDismissRequest=onDismiss,title={Text(if(initialName.isBlank())"Add family member" else "Edit family member")},text={OutlinedTextField(name,{name=it},label={Text("Name *")},singleLine=true,shape=RoundedCornerShape(14.dp))},confirmButton={Button(onClick={onSave(name)},enabled=name.isNotBlank()){Text(if(initialName.isBlank())"Add member" else "Save changes")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})}
@Composable internal fun AccountDialog(onDismiss:()->Unit,onSave:(String,String,Double)->Unit,hindi:Boolean){var name by remember{mutableStateOf("")};var kind by remember{mutableStateOf("Cash")};var opening by remember{mutableStateOf("0")};AlertDialog(onDismissRequest=onDismiss,title={Text("Add account")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){OutlinedTextField(name,{name=it},label={Text("Account name *")},singleLine=true,shape=RoundedCornerShape(14.dp));SelectField("Account type",kind,listOf("Account","UPI","Credit Card","Cash","Wallet","Bank"),{kind=it});OutlinedTextField(opening,{opening=it},label={Text("Opening balance (₹)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,shape=RoundedCornerShape(14.dp))}},confirmButton={Button(onClick={onSave(name,kind,opening.toDoubleOrNull()?:0.0)},enabled=name.isNotBlank()){Text("Save account")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})}
@Composable internal fun BudgetDialog(month:YearMonth,members:List<MemberEntity>,categories:List<CategoryEntity>,onDismiss:()->Unit,onSave:(String,Double,Long)->Unit,hindi:Boolean){var category by remember{mutableStateOf("All expenses")};var amount by remember{mutableStateOf("")};var member by remember{mutableStateOf("Household")};val cats=listOf("All expenses")+(categories.filter{it.type=="Expense"}.map{it.name}.ifEmpty{FinoraViewModel.expenseCategories});AlertDialog(onDismissRequest=onDismiss,title={Text("Set monthly budget")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){Text(month.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")),color=Color.Gray);SelectField("Category",category,cats,{category=it});OutlinedTextField(amount,{amount=it},label={Text("Limit (₹) *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,shape=RoundedCornerShape(14.dp));SelectField("For",member,listOf("Household")+members.map{it.name},{member=it})}},confirmButton={Button(onClick={onSave(category,amount.toDoubleOrNull()?:0.0,members.find{it.name==member}?.id?:0)},enabled=(amount.toDoubleOrNull()?:0.0)>0){Text("Save budget")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})}
@Composable internal fun ReminderDialog(accounts:List<AccountEntity>,categories:List<CategoryEntity>,onDismiss:()->Unit,onSave:(String,Double,String,String,Long,String,String)->Unit,hindi:Boolean){var title by remember{mutableStateOf("")};var amount by remember{mutableStateOf("")};var date by remember{mutableStateOf(LocalDate.now().toString())};var reminderType by remember{mutableStateOf("Expense")};var category by remember{mutableStateOf("Bills")};var account by remember{mutableStateOf(accounts.firstOrNull()?.id?:0L)};var repeat by remember{mutableStateOf("Never")};var error by remember{mutableStateOf("")};val catOptions=categories.filter{it.type==reminderType}.map{it.name}.ifEmpty{if(reminderType=="Income")FinoraViewModel.incomeCategories else FinoraViewModel.expenseCategories};AlertDialog(onDismissRequest=onDismiss,title={Text("Add payment reminder")},text={Column(Modifier.heightIn(max=520.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){Text("A reminder never creates a transaction. You'll enter and confirm it separately.",fontSize=12.sp,color=Color.Gray);OutlinedTextField(title,{title=it},label={Text("Reminder title *")},singleLine=true,shape=RoundedCornerShape(14.dp));OutlinedTextField(amount,{amount=it},label={Text("Expected amount (₹)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,shape=RoundedCornerShape(14.dp));OutlinedTextField(date,{date=it},label={Text("Due date (YYYY-MM-DD)")},singleLine=true,shape=RoundedCornerShape(14.dp));SelectField("Reminder type",reminderType,listOf("Expense","Income"),{reminderType=it;category=if(it=="Income")"Salary" else "Bills"});SelectField("Category",category,catOptions,{category=it});SelectField("Account",accounts.find{it.id==account}?.name?:"Select account",accounts.map{it.name},{name->account=accounts.find{it.name==name}?.id?:account});SelectField("Repeat",repeat,listOf("Never","Monthly","Yearly"),{repeat=it});if(error.isNotBlank())Text(error,color=Color(0xFFD43F4F),fontSize=12.sp)}},confirmButton={Button(onClick={if(title.isBlank())error="Enter a reminder title." else if(runCatching{LocalDate.parse(date)}.isFailure)error="Enter a valid date in YYYY-MM-DD format." else {error="";onSave(title,amount.toDoubleOrNull()?:0.0,date,category,account,repeat,reminderType)}},enabled=title.isNotBlank()&&accounts.isNotEmpty()){Text("Save reminder")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})}
@Composable internal fun CategoryDialog(onDismiss:()->Unit,onSave:(String,String)->Unit,hindi:Boolean){var name by remember{mutableStateOf("")};var type by remember{mutableStateOf("Expense")};AlertDialog(onDismissRequest=onDismiss,title={Text("Add custom category")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){OutlinedTextField(name,{name=it},label={Text("Category name")},singleLine=true,shape=RoundedCornerShape(14.dp));SelectField("Type",type,listOf("Income","Expense"),{type=it})}},confirmButton={Button(onClick={onSave(name,type)},enabled=name.isNotBlank()){Text("Add category")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})}

private fun csvEscape(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

@Composable
internal fun ReportDialog(
    txs: List<TransactionEntity>,
    members: List<MemberEntity>,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onExport: (String) -> Unit,
    hindi: Boolean
) {
    var from by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
    var to by remember { mutableStateOf(LocalDate.now().toString()) }
    var type by remember { mutableStateOf("All") }
    var category by remember { mutableStateOf("All") }
    var member by remember { mutableStateOf("Everyone") }
    var account by remember { mutableStateOf("All accounts") }
    val report = txs.filter { tx ->
        tx.date >= from && tx.date <= to &&
            (type == "All" || tx.type == type) &&
            (category == "All" || tx.category == category) &&
            (account == "All accounts" || accounts.find { it.id == tx.accountId }?.name == account) &&
            (member == "Everyone" || splitMap(tx.beneficiarySplits).containsKey(members.find { it.name == member }?.id ?: -1L) || members.find { it.name == member }?.id == tx.payerMemberId)
    }
    val selectedMemberId = members.find { it.name == member }?.id ?: 0L
    val income = report.filter { it.type == "Income" }.sumOf { it.amount }
    val expense = report.filter { it.type == "Expense" }.sumOf { tx ->
        if (member == "Everyone") tx.amount else splitMap(tx.beneficiarySplits)[selectedMemberId]
            ?: if (tx.beneficiarySplits.isBlank() && tx.payerMemberId == selectedMemberId) tx.amount else 0.0
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reports & export") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Custom date range · dates YYYY-MM-DD", fontSize = 11.sp, color = Color.Gray)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedTextField(from, { from = it }, Modifier.weight(1f), label = { Text("From") }, singleLine = true)
                    OutlinedTextField(to, { to = it }, Modifier.weight(1f), label = { Text("To") }, singleLine = true)
                }
                SelectField("Type", type, listOf("All", "Income", "Expense", "Transfer"), { type = it })
                SelectField("Category", category, listOf("All") + txs.map { it.category }.distinct(), { category = it })
                SelectField("Account", account, listOf("All accounts") + accounts.map { it.name }, { account = it })
                SelectField("Member", member, listOf("Everyone") + members.map { it.name }, { member = it })
                Card(shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF3F2FF))) {
                    Column(Modifier.padding(14.dp)) {
                        Text("${report.size} transactions", fontWeight = FontWeight.SemiBold)
                        Text("Income ${formatInr(income)} · Expenses ${formatInr(expense)} · Savings ${formatInr(income - expense)}", fontSize = 12.sp, color = Color.Gray)
                    }
                }
                Text("CSV contains manually entered transaction details and split allocations.", fontSize = 11.sp, color = Color.Gray)
            }
        },
        confirmButton = {
            Button(onClick = {
                val rows = buildList {
                    add(listOf("Date", "Type", "Amount INR", "Category", "Account", "Description", "Member", "Scope", "Split method", "Beneficiary splits", "Note", "Tags"))
                    report.forEach { tx ->
                        add(listOf(tx.date, tx.type, tx.amount.toString(), tx.category,
                            accounts.find { it.id == tx.accountId }?.name.orEmpty(), tx.description,
                            members.find { it.id == tx.payerMemberId }?.name.orEmpty(), tx.scope,
                            tx.splitMethod, tx.beneficiarySplits, tx.note, tx.tags))
                    }
                }
                val csv = rows.joinToString("\n") { row ->
                    row.joinToString(",") { cell -> csvEscape(cell) }
                }
                onExport(csv)
            }, enabled = report.isNotEmpty()) { Text("Export CSV") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
