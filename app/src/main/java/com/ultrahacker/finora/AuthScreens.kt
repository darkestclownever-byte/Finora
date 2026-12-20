package com.ultrahacker.finora

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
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
    onRegister: (String, String, String, String) -> Unit,
    onGoogleSignIn: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth().height(255.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF174B3C), Color(0xFF0C3028), Color(0xFF09251F))))
        ) {
            Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 26.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(15.dp), color = Color.White.copy(alpha = .08f), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFC5A365).copy(alpha = .65f)), modifier = Modifier.size(48.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("F", color = Color(0xFFD8BD81), fontFamily = FontFamily.Serif, fontSize = 29.sp, fontWeight = FontWeight.Bold) }
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text("FINORA", color = Color.White, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, letterSpacing = 2.2.sp)
                        Text("PRIVATE FAMILY FINANCE", color = Color(0xFFC5A365), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text("WEALTH, WITHIN REACH", color = Color(0xFFD8BD81), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp)
                Text("Your family's money,\nbeautifully in order.", color = Color.White, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 25.sp, lineHeight = 30.sp)
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).offset(y = (-25).dp),
            shape = RoundedCornerShape(27.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFC5A365).copy(alpha = .35f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if(invite!=null) "INVITATION" else if(creating) "GET STARTED" else "WELCOME BACK", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Text(if(invite!=null) "Accept your family invite" else if(creating) "Create your account" else "Sign in to Finora", fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = MaterialTheme.colorScheme.onSurface)
                Text(if(invite!=null) "Use the invited email and mobile number to securely join your household." else "A considered view of your family's finances, all in one place.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                if(creating) OutlinedTextField(name,{name=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Full name *")},leadingIcon={Icon(Icons.Default.Person,null,tint=MaterialTheme.colorScheme.primary)},shape=RoundedCornerShape(15.dp))
                if(creating||invite!=null) OutlinedTextField(phone,{phone=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Mobile number *")},leadingIcon={Icon(Icons.Default.Phone,null,tint=MaterialTheme.colorScheme.primary)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),shape=RoundedCornerShape(15.dp))
                OutlinedTextField(email,{email=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Email *")},leadingIcon={Icon(Icons.Default.Mail,null,tint=MaterialTheme.colorScheme.primary)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),shape=RoundedCornerShape(15.dp))
                OutlinedTextField(password,{password=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Password *")},leadingIcon={Icon(Icons.Default.Lock,null,tint=MaterialTheme.colorScheme.primary)},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),shape=RoundedCornerShape(15.dp))
                if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error,fontSize=12.sp)
                Button(onClick={
                    if(creating) onRegister(name,phone,email,password)
                    else onLogin(email,password,phone)
                },modifier=Modifier.fillMaxWidth().height(53.dp),enabled=!busy&&email.contains("@")&&password.length>=6&&(!creating||name.isNotBlank()&&phone.isNotBlank())&&(invite==null||phone.isNotBlank()),shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC5A365),contentColor=Color(0xFF0C3028))) {
                    if(busy) CircularProgressIndicator(Modifier.size(20.dp),color=Color(0xFF0C3028),strokeWidth=2.dp) else Text(if(creating)"Create account" else if(invite!=null)"Sign in to review invite" else "Sign in",fontWeight=FontWeight.Bold)
                }
                if (creating) Text("We'll email a verification link. Your household setup completes after you verify.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    Text("OR", color = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                }
                OutlinedButton(onClick = onGoogleSignIn, modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !busy, shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFC5A365).copy(alpha = .55f))) {
                    Text("G", color = Color(0xFF4285F4), fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif)
                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick={creating=!creating},modifier=Modifier.align(Alignment.CenterHorizontally),enabled=!busy){Text(if(creating)"Already registered? Sign in" else "New to Finora? Create an account")}
            }
        }
        Text("SECURE FIREBASE SIGN-IN · PRIVATE HOUSEHOLD SYNC", modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).offset(y = (-10).dp), fontSize = 9.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .55f), letterSpacing = 1.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
internal fun InviteMemberDialog(onDismiss:()->Unit,onSend:(String,String,String,String)->Unit) {
    var name by remember { mutableStateOf("") }; var email by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var relation by remember { mutableStateOf("Spouse") }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=onDismiss,title={Text("Invite family member")},text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("The invitation appears inside Finora. An email notification is also queued; delivery needs the Firebase Trigger Email extension and SMTP setup.",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurface.copy(alpha=.62f))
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
        Text("Accepting adds this household to your account and makes it active. Your other household data remains saved; switch households later in Settings.",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurface.copy(alpha=.62f))
        OutlinedTextField(name,{name=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Name *")},shape=RoundedCornerShape(14.dp))
        OutlinedTextField(phone,{phone=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Mobile number *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),shape=RoundedCornerShape(14.dp))
        (member?.email?.takeIf { it.isNotBlank() } ?: invite?.invitedEmail?.takeIf { it.isNotBlank() })?.let { Text("Invitation for: $it",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurface.copy(alpha=.62f)) }
        (member?.relation?.takeIf { it.isNotBlank() } ?: invite?.relation?.takeIf { it.isNotBlank() })?.let { Text("Relation: $it",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurface.copy(alpha=.62f)) }
        if(message.isNotBlank())Text(message,color=Color(0xFFD34D58),fontSize=12.sp)
    }},confirmButton={Button(onClick={onAccept(name,phone)},enabled=!busy&&name.isNotBlank()&&phone.filter{it.isDigit()}.length>=10){Text(if(busy)"Accepting…" else "Accept invite")}},dismissButton={TextButton(onClick=onDismiss){Text("Not now")}})
}
