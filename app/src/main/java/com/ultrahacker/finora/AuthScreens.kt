package com.ultrahacker.finora

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.finora.data.InviteLink
import com.ultrahacker.finora.data.MemberEntity

@Composable
internal fun AuthScreen(
    invite: InviteLink?,
    message: String,
    busy: Boolean,
    onLogin: (String, String, String) -> Unit,
    onRegister: (String, String, String, String) -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=24.dp), horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
        Spacer(Modifier.height(28.dp))
        Surface(shape=RoundedCornerShape(24.dp),color=Color(0xFFEAE9FF),modifier=Modifier.size(70.dp)){Box(contentAlignment=Alignment.Center){Icon(Icons.Default.AccountBalanceWallet,null,tint=Color(0xFF625CE5),modifier=Modifier.size(35.dp))}}
        Spacer(Modifier.height(14.dp));Text("Finora",fontSize=30.sp,fontWeight=FontWeight.Bold);Text("Your family's finances, securely together",color=Color.Gray,fontSize=13.sp)
        Spacer(Modifier.height(24.dp))
        Card(shape=RoundedCornerShape(26.dp),modifier=Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(if(invite!=null)"Accept your family invite" else if(creating)"Create your Finora account" else "Welcome back",fontSize=20.sp,fontWeight=FontWeight.Bold)
            Text(if(invite!=null)"Sign in with the invited email and mobile number, or create your account." else "Sign in or create an account. Finance data syncs to your household in Firebase.",fontSize=12.sp,color=Color.Gray)
            if(creating) OutlinedTextField(name,{name=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Full name *")},leadingIcon={Icon(Icons.Default.Person,null)},shape=RoundedCornerShape(14.dp))
            if(creating||invite!=null) OutlinedTextField(phone,{phone=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Mobile number *")},leadingIcon={Icon(Icons.Default.Phone,null)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),shape=RoundedCornerShape(14.dp))
            OutlinedTextField(email,{email=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Email *")},leadingIcon={Icon(Icons.Default.Mail,null)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),shape=RoundedCornerShape(14.dp))
            OutlinedTextField(password,{password=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Password *")},leadingIcon={Icon(Icons.Default.Lock,null)},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),shape=RoundedCornerShape(14.dp))
            if(message.isNotBlank()) Text(message,color=Color(0xFFD34D58),fontSize=12.sp)
            Button(onClick={
                if(creating) onRegister(name,phone,email,password)
                else onLogin(email,password,phone)
            },modifier=Modifier.fillMaxWidth().height(50.dp),enabled=!busy&&email.contains("@")&&password.length>=6&&(!creating||name.isNotBlank()&&phone.isNotBlank())&&(invite==null||phone.isNotBlank()),shape=RoundedCornerShape(15.dp)) {
                if(busy) CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp) else Text(if(creating)"Create account" else if(invite!=null)"Sign in to review invite" else "Sign in")
            }
            TextButton(onClick={creating=!creating},modifier=Modifier.align(Alignment.CenterHorizontally),enabled=!busy){Text(if(creating)"Already registered? Sign in" else "New to Finora? Create account")}
        } }
        Spacer(Modifier.height(16.dp));Text("Firebase sign-in · Household data is cloud-synced",fontSize=11.sp,color=Color.Gray);Spacer(Modifier.height(28.dp))
    }
}

@Composable
internal fun InviteMemberDialog(onDismiss:()->Unit,onSend:(String,String,String,String)->Unit) {
    var name by remember { mutableStateOf("") }; var email by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var relation by remember { mutableStateOf("Spouse") }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=onDismiss,title={Text("Invite family member")},text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("The invitation appears inside Finora. An email notification is also queued; delivery needs the Firebase Trigger Email extension and SMTP setup.",fontSize=12.sp,color=Color.Gray)
        OutlinedTextField(name,{name=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Full name *")},shape=RoundedCornerShape(14.dp))
        OutlinedTextField(phone,{phone=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Mobile number *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),shape=RoundedCornerShape(14.dp))
        OutlinedTextField(email,{email=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Email address *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),shape=RoundedCornerShape(14.dp))
        SelectField("Relation *",relation,listOf("Spouse","Child","Parent","Sibling","Grandparent","Other"),{relation=it})
        if(error.isNotBlank())Text(error,color=Color(0xFFD34D58),fontSize=12.sp)
    }},confirmButton={Button(onClick={when{ name.isBlank()->error="Enter their name."; phone.filter{it.isDigit()}.length<10->error="Enter a valid mobile number."; !email.contains("@")||email.endsWith("@")->error="Enter a valid email address."; relation.isBlank()->error="Choose a relation."; else->{error="";onSend(name.trim(),email.trim(),phone.trim(),relation)} }}){Text("Invite in Finora")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

@Composable
internal fun AcceptInviteDialog(member: MemberEntity?, invite: InviteLink?, onDismiss:()->Unit, onAccept:(String,String)->Unit, busy:Boolean, message:String) {
    var name by remember(member?.id, invite?.inviteId) { mutableStateOf(member?.name ?: invite?.inviteeName.orEmpty()) }
    var phone by remember(member?.id, invite?.inviteId) { mutableStateOf(member?.phone ?: invite?.inviteePhone.orEmpty()) }
    AlertDialog(onDismissRequest=onDismiss,title={Text("Accept family invitation")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        invite?.householdName?.takeIf { it.isNotBlank() }?.let { Text("Household: $it",fontWeight=FontWeight.SemiBold,fontSize=13.sp) }
        Text("Accepting adds this household to your account and makes it active. Your other household data remains saved; switch households later in Settings.",fontSize=12.sp,color=Color.Gray)
        OutlinedTextField(name,{name=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Name *")},shape=RoundedCornerShape(14.dp))
        OutlinedTextField(phone,{phone=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Mobile number *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),shape=RoundedCornerShape(14.dp))
        (member?.email?.takeIf { it.isNotBlank() } ?: invite?.invitedEmail?.takeIf { it.isNotBlank() })?.let { Text("Invitation for: $it",fontSize=12.sp,color=Color.Gray) }
        (member?.relation?.takeIf { it.isNotBlank() } ?: invite?.relation?.takeIf { it.isNotBlank() })?.let { Text("Relation: $it",fontSize=12.sp,color=Color.Gray) }
        if(message.isNotBlank())Text(message,color=Color(0xFFD34D58),fontSize=12.sp)
    }},confirmButton={Button(onClick={onAccept(name,phone)},enabled=!busy&&name.isNotBlank()&&phone.filter{it.isDigit()}.length>=10){Text(if(busy)"Accepting…" else "Accept invite")}},dismissButton={TextButton(onClick=onDismiss){Text("Not now")}})
}
