package com.vahab.taskmanager

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser
import java.io.OutputStreamWriter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class Person(val id: Long, val name: String, val phone:String="", val nationalId:String="", val position:String="", val department:String="", val notes:String="")
data class TaskItem(val id: Long, val title: String, val description: String, val letterNo: String, val startDate: String, val deadline: String, val status: String, val people: String)
data class StageItem(val id: Long, val description: String, val letterNo: String, val date: String, val status: String)

class Db(context: android.content.Context) : SQLiteOpenHelper(context, "tasks.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, phone TEXT DEFAULT '', national_id TEXT DEFAULT '', position TEXT DEFAULT '', department TEXT DEFAULT '', notes TEXT DEFAULT '')")
        db.execSQL("CREATE TABLE tasks(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, description TEXT, letter_no TEXT, start_date TEXT, deadline TEXT, status TEXT)")
        db.execSQL("CREATE TABLE assignments(task_id INTEGER, person_id INTEGER, PRIMARY KEY(task_id, person_id))")
        db.execSQL("CREATE TABLE stages(id INTEGER PRIMARY KEY AUTOINCREMENT, task_id INTEGER, description TEXT, letter_no TEXT, stage_date TEXT, status TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if(oldVersion < 2) {
            db.execSQL("ALTER TABLE people ADD COLUMN phone TEXT DEFAULT ''")
            db.execSQL("ALTER TABLE people ADD COLUMN national_id TEXT DEFAULT ''")
            db.execSQL("ALTER TABLE people ADD COLUMN position TEXT DEFAULT ''")
            db.execSQL("ALTER TABLE people ADD COLUMN department TEXT DEFAULT ''")
            db.execSQL("ALTER TABLE people ADD COLUMN notes TEXT DEFAULT ''")
        }
    }
    fun addPerson(name:String, phone:String="", nationalId:String="", position:String="", department:String="", notes:String="") {
        writableDatabase.insertOrThrow("people",null,ContentValues().apply { put("name",name.trim()); put("phone",phone); put("national_id",nationalId); put("position",position); put("department",department); put("notes",notes) })
    }
    fun updatePerson(id:Long,name:String,phone:String,nationalId:String,position:String,department:String,notes:String) {
        writableDatabase.update("people",ContentValues().apply { put("name",name.trim()); put("phone",phone); put("national_id",nationalId); put("position",position); put("department",department); put("notes",notes) },"id=?",arrayOf(id.toString()))
    }
    fun deletePerson(id:Long) { writableDatabase.delete("people","id=?",arrayOf(id.toString())) }
    fun people(): List<Person> {
        val out=mutableListOf<Person>()
        readableDatabase.rawQuery("SELECT id,name,phone,national_id,position,department,notes FROM people ORDER BY name",null).use { c ->
            while(c.moveToNext()) out.add(Person(c.getLong(0),c.getString(1),c.getString(2) ?: "",c.getString(3) ?: "",c.getString(4) ?: "",c.getString(5) ?: "",c.getString(6) ?: ""))
        }
        return out
    }
    fun addTask(title:String, desc:String, letter:String, start:String, deadline:String, status:String, ids:List<Long>) {
        val db=writableDatabase
        val id=db.insert("tasks", null, ContentValues().apply {
            put("title",title); put("description",desc); put("letter_no",letter); put("start_date",start); put("deadline",deadline); put("status",status)
        })
        ids.forEach { pid -> db.insert("assignments", null, ContentValues().apply { put("task_id",id); put("person_id",pid) }) }
    }
    fun tasks(query:String=""): List<TaskItem> {
        val out=mutableListOf<TaskItem>()
        val sql="""SELECT t.id,t.title,t.description,t.letter_no,t.start_date,t.deadline,t.status,
            COALESCE((SELECT group_concat(p.name, ', ') FROM assignments a JOIN people p ON p.id=a.person_id WHERE a.task_id=t.id),'بدون مسئول')
            FROM tasks t
            WHERE t.title LIKE ? OR t.letter_no LIKE ? OR EXISTS
            (SELECT 1 FROM assignments a JOIN people p ON p.id=a.person_id WHERE a.task_id=t.id AND p.name LIKE ?)
            ORDER BY t.id DESC"""
        readableDatabase.rawQuery(sql, arrayOf("%$query%","%$query%","%$query%")).use { c ->
            while(c.moveToNext()) out.add(TaskItem(c.getLong(0),c.getString(1),c.getString(2) ?: "",c.getString(3) ?: "",c.getString(4) ?: "",c.getString(5) ?: "",c.getString(6) ?: "",c.getString(7) ?: ""))
        }
        return out
    }
    fun stages(taskId:Long): List<StageItem> {
        val out=mutableListOf<StageItem>()
        readableDatabase.rawQuery("SELECT id,description,letter_no,stage_date,status FROM stages WHERE task_id=? ORDER BY id", arrayOf(taskId.toString())).use { c ->
            while(c.moveToNext()) out.add(StageItem(c.getLong(0),c.getString(1) ?: "",c.getString(2) ?: "",c.getString(3) ?: "",c.getString(4) ?: ""))
        }
        return out
    }
    fun updateStage(stageId:Long, desc:String, letter:String, date:String, status:String) {
        writableDatabase.update("stages",ContentValues().apply { put("description",desc); put("letter_no",letter); put("stage_date",date); put("status",status) },"id=?",arrayOf(stageId.toString()))
    }
    fun deleteStage(stageId:Long) { writableDatabase.delete("stages","id=?",arrayOf(stageId.toString())) }
    fun deleteTask(taskId:Long) {
        val db=writableDatabase
        db.beginTransaction()
        try {
            db.delete("stages","task_id=?",arrayOf(taskId.toString()))
            db.delete("assignments","task_id=?",arrayOf(taskId.toString()))
            db.delete("tasks","id=?",arrayOf(taskId.toString()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun assignedPeople(taskId:Long): Set<Long> {
        val out=mutableSetOf<Long>()
        readableDatabase.rawQuery("SELECT person_id FROM assignments WHERE task_id=?", arrayOf(taskId.toString())).use { c ->
            while(c.moveToNext()) out.add(c.getLong(0))
        }
        return out
    }
    fun updateTask(taskId:Long, title:String, desc:String, letter:String, start:String, deadline:String, status:String, ids:List<Long>) {
        val db=writableDatabase
        db.beginTransaction()
        try {
            db.update("tasks",ContentValues().apply {
                put("title",title); put("description",desc); put("letter_no",letter)
                put("start_date",start); put("deadline",deadline); put("status",status)
            },"id=?",arrayOf(taskId.toString()))
            db.delete("assignments","task_id=?",arrayOf(taskId.toString()))
            ids.forEach { pid -> db.insert("assignments",null,ContentValues().apply { put("task_id",taskId); put("person_id",pid) }) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun addStage(taskId:Long, desc:String, letter:String, date:String, status:String) {
        writableDatabase.insert("stages",null,ContentValues().apply {
            put("task_id",taskId); put("description",desc); put("letter_no",letter); put("stage_date",date); put("status",status)
        })
    }
}

class MainActivity : Activity() {
    private lateinit var db: Db
    private lateinit var list: LinearLayout
    private lateinit var search: EditText
    private lateinit var countLabel: TextView
    private lateinit var detailFilter: EditText
    private lateinit var filterType: Spinner
    private lateinit var sortType: Spinner
    private lateinit var sortDirection: Button
    private var ascending = true
    private var filterMode = "active"
    private val statuses = arrayOf("جدید","در حال انجام","در انتظار پاسخ","انجام‌شده","متوقف‌شده")
    private val navy = Color.rgb(25,  forty(), 75)
    private val accent = Color.rgb(31, 145, 155)
    private fun forty() = 48

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db=Db(this)
        window.statusBarColor=Color.rgb(19,38,66)
        window.navigationBarColor=Color.rgb(19,38,66)
        render()
    }
    private fun bg(color:Int, radius:Float=18f, stroke:Int?=null): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius=radius; if(stroke!=null) setStroke(1,stroke) }
    private fun text(value:String, size:Float, color:Int=Color.rgb(35,48,66), bold:Boolean=false): TextView =
        TextView(this).apply { text=value; textSize=size; setTextColor(color); if(bold) setTypeface(null,Typeface.BOLD) }
    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
    private fun render() {
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(12),dp(16),dp(10)); setBackgroundColor(Color.rgb(244,247,251)) }
        val header=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(18),dp(20),dp(18))
            background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(19,38,66),Color.rgb(29,91,112))).apply { cornerRadius=dp(22).toFloat() }
        }
        header.addView(text("مدیریت وظایف",24f,Color.WHITE,true))
        header.addView(text("پیگیری مکاتبات و مسئولیت‌ها",13f,Color.rgb(215,232,239)).apply { setPadding(0,dp(5),0,0) })
        header.addView(Button(this).apply { text="☰ منو"; isAllCaps=false; setTextColor(Color.WHITE); background=bg(Color.TRANSPARENT); setOnClickListener { showDrawer() } })
        root.addView(header,LinearLayout.LayoutParams(-1,-2))
        val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; setPadding(0,dp(12),0,dp(8)) }
        val addPerson=Button(this).apply { text="＋ افزودن فرد"; isAllCaps=false; textSize=14f; elevation=0f; setTextColor(navy); background=bg(Color.WHITE,dp(14).toFloat(),Color.rgb(225,232,240)); setOnClickListener { addPersonDialog() } }
        val addTask=Button(this).apply { text="＋ وظیفه جدید"; isAllCaps=false; textSize=14f; elevation=0f; setTextColor(Color.WHITE); background=bg(accent,dp(14).toFloat()); setOnClickListener { addTaskDialog() } }
        actions.addView(addPerson,LinearLayout.LayoutParams(0,dp(48),1f).apply { marginEnd=dp(6) })
        actions.addView(addTask,LinearLayout.LayoutParams(0,dp(48),1f).apply { marginStart=dp(6) })
        root.addView(actions)
        search=EditText(this).apply {
            hint="جستجو در نام فرد، عنوان یا شماره نامه"; textSize=14f; isSingleLine=true
            setPadding(dp(14),0,dp(14),0); background=bg(Color.WHITE,dp(14).toFloat(),Color.rgb(225,232,240))
        }
        root.addView(search,LinearLayout.LayoutParams(-1,dp(50)).apply { topMargin=dp(4); bottomMargin=dp(8) })
        val filterRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        filterType=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("همه موارد","عنوان","نام فرد","تاریخ مهلت")) }
        detailFilter=EditText(this).apply { hint="عبارت فیلتر"; textSize=13f; isSingleLine=true; setPadding(dp(10),0,dp(10),0); background=bg(Color.WHITE,dp(12).toFloat(),Color.rgb(225,232,240)) }
        filterRow.addView(filterType,LinearLayout.LayoutParams(dp(112),dp(46)))
        filterRow.addView(detailFilter,LinearLayout.LayoutParams(0,dp(46),1f).apply { marginStart=dp(7) })
        root.addView(filterRow,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(6) })
        val sortRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        sortType=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("مرتب‌سازی: مهلت پاسخ","مرتب‌سازی: عنوان","مرتب‌سازی: نام فرد","مرتب‌سازی: وضعیت")) }
        sortDirection=Button(this).apply { text="صعودی ↑"; textSize=12f; setOnClickListener { ascending=!ascending; text=if(ascending) "صعودی ↑" else "نزولی ↓"; refresh(search.text.toString()) } }
        sortRow.addView(sortType,LinearLayout.LayoutParams(0,dp(44),1f))
        sortRow.addView(sortDirection,LinearLayout.LayoutParams(dp(105),dp(44)))
        root.addView(sortRow,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(6) })
        val filters=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        val activeBtn=filterButton("جاری", "active")
        val doneBtn=filterButton("انجام‌شده", "done")
        val allBtn=filterButton("همه", "all")
        filters.addView(activeBtn,LinearLayout.LayoutParams(0,dp(42),1f).apply { marginEnd=dp(4) })
        filters.addView(doneBtn,LinearLayout.LayoutParams(0,dp(42),1f).apply { marginStart=dp(4); marginEnd=dp(4) })
        filters.addView(allBtn,LinearLayout.LayoutParams(0,dp(42),1f).apply { marginStart=dp(4) })
        root.addView(filters)
        countLabel=text("",12f,Color.rgb(105,119,137)).apply { setPadding(dp(3),dp(9),0,dp(4)) }
        root.addView(countLabel)
        val sc=ScrollView(this).apply { clipToPadding=false }
        list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,0,0,dp(8)) }
        sc.addView(list)
        root.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
        val bottom=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
        bottom.addView(Button(this).apply { text="خانه"; isAllCaps=false; setOnClickListener { render() } },LinearLayout.LayoutParams(0,dp(48),1f))
        bottom.addView(Button(this).apply { text="وظایف"; isAllCaps=false; setOnClickListener { render() } },LinearLayout.LayoutParams(0,dp(48),1f))
        bottom.addView(Button(this).apply { text="نفرات"; isAllCaps=false; setOnClickListener { peopleScreen() } },LinearLayout.LayoutParams(0,dp(48),1f))
        root.addView(bottom)
        setContentView(root)
        search.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?, start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?, start:Int,before:Int,count:Int) { refresh(s?.toString() ?: "") }
            override fun afterTextChanged(s:Editable?) {}
        })
        detailFilter.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?, start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?, start:Int,before:Int,count:Int) { refresh(search.text.toString()) }
            override fun afterTextChanged(s:Editable?) {}
        })
        filterType.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent:AdapterView<*>?) {}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) { refresh(search.text.toString()) }
        }
        sortType.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent:AdapterView<*>?) {}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) { refresh(search.text.toString()) }
        }
        updateFilterButtons(activeBtn,doneBtn,allBtn)
        refresh()
    }
    private fun filterButton(label:String, mode:String): TextView = TextView(this).apply {
        text=label; gravity=Gravity.CENTER; textSize=14f; typeface=Typeface.DEFAULT_BOLD
        setOnClickListener { filterMode=mode; refresh(); val parent=(parent as? LinearLayout); parent?.let { for(i in 0 until it.childCount) { val v=it.getChildAt(i); if(v is TextView) { val m=when(i){0->"active";1->"done";else->"all"}; v.background=bg(if(m==filterMode) accent else Color.WHITE,dp(13).toFloat(),if(m==filterMode)null else Color.rgb(225,232,240)); v.setTextColor(if(m==filterMode) Color.WHITE else navy) } } } }
    }
    private fun updateFilterButtons(a:TextView,d:TextView,all:TextView) {
        listOf(a to "active",d to "done",all to "all").forEach { (v,m) -> v.background=bg(if(m==filterMode) accent else Color.WHITE,dp(13).toFloat(),if(m==filterMode)null else Color.rgb(225,232,240)); v.setTextColor(if(m==filterMode) Color.WHITE else navy) }
    }
    private fun refresh(q:String="") {
        if(!::list.isInitialized) return
        list.removeAllViews()
        val all=db.tasks(q)
        var items=when(filterMode) { "done"->all.filter{it.status=="انجام‌شده"}; "all"->all; else->all.filter{it.status!="انجام‌شده"} }
        val term=if(::detailFilter.isInitialized) detailFilter.text.toString().trim() else ""
        if(term.isNotEmpty()) items=when(if(::filterType.isInitialized) filterType.selectedItemPosition else 0) {
            1 -> items.filter { it.title.contains(term,true) }
            2 -> items.filter { it.people.contains(term,true) }
            3 -> items.filter { it.deadline.contains(term,true) }
            else -> items.filter { it.title.contains(term,true) || it.people.contains(term,true) || it.deadline.contains(term,true) }
        }
        items=when(if(::sortType.isInitialized) sortType.selectedItemPosition else 0) {
            1 -> if(ascending) items.sortedBy { it.title.lowercase(Locale.ROOT) } else items.sortedByDescending { it.title.lowercase(Locale.ROOT) }
            2 -> if(ascending) items.sortedBy { it.people.lowercase(Locale.ROOT) } else items.sortedByDescending { it.people.lowercase(Locale.ROOT) }
            3 -> {
                val order=listOf("جدید","در حال انجام","در انتظار پاسخ","متوقف‌شده","انجام‌شده")
                if(ascending) items.sortedBy { order.indexOf(it.status).let { n -> if(n<0) Int.MAX_VALUE else n } }
                else items.sortedByDescending { order.indexOf(it.status).let { n -> if(n<0) Int.MIN_VALUE else n } }
            }
            else -> if(ascending) items.sortedBy { it.deadline.ifBlank { "9999/99/99" } } else items.sortedByDescending { it.deadline.ifBlank { "" } }
        }
        countLabel.text="نمایش ${items.size} وظیفه"
        if(items.isEmpty()) {
            val empty=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER; setPadding(dp(18),dp(42),dp(18),dp(42)); background=bg(Color.WHITE,dp(18).toFloat()) }
            empty.addView(text(if(filterMode=="active") "همه کارها روبه‌راه است!" else "موردی برای نمایش وجود ندارد",18f,navy,true))
            empty.addView(text("برای شروع، یک وظیفه جدید ثبت کن",13f,Color.GRAY).apply { setPadding(0,dp(8),0,0) })
            list.addView(empty); return
        }
        items.forEach { t ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(14),dp(16),dp(14)); background=bg(Color.WHITE,dp(18).toFloat(),Color.rgb(231,236,243)); elevation=dp(2).toFloat() }
            val top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
            top.addView(text(t.title,17f,navy,true),LinearLayout.LayoutParams(0,-2,1f))
            val statusColor=when(t.status) { "انجام‌شده"->Color.rgb(35,125,83); "متوقف‌شده"->Color.rgb(177,70,70); "در انتظار پاسخ"->Color.rgb(177,119,35); "جدید"->Color.rgb(66,104,166); else->accent }; val statusBg=when(t.status) { "انجام‌شده"->Color.rgb(225,244,234); "متوقف‌شده"->Color.rgb(252,232,232); "در انتظار پاسخ"->Color.rgb(250,241,222); "جدید"->Color.rgb(231,239,251); else->Color.rgb(225,243,245) }; val chip=text(t.status,11f,statusColor,true).apply { setPadding(dp(9),dp(5),dp(9),dp(5)); background=bg(statusBg,dp(20).toFloat()) }
            top.addView(chip)
            card.addView(top)
            card.addView(text("مسئول: ${t.people}",13f,Color.rgb(89,105,124)).apply { setPadding(0,dp(10),0,dp(4)) })
            if(t.letterNo.isNotBlank()) card.addView(text("شماره نامه: ${t.letterNo}",12f,Color.rgb(89,105,124)))
            card.addView(text("مهلت پاسخ: ${t.deadline.ifBlank{"تعیین نشده"}}",13f,Color.rgb(31,105,117),true).apply { setPadding(0,dp(7),0,dp(2)) })
            card.addView(text("برای مشاهده جزئیات و مراحل لمس کن",11f,Color.rgb(145,155,168)).apply { setPadding(0,dp(8),0,0) })
            card.setOnClickListener { taskDetails(t) }
            list.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(10) })
        }
    }
    private fun field(hintText:String): EditText = EditText(this).apply { hint=hintText; textSize=14f; setPadding(dp(12),dp(4),dp(12),dp(4)); minHeight=dp(48); background=bg(Color.rgb(247,249,252),dp(12).toFloat(),Color.rgb(225,232,240)) }
    private fun dateTimeField(label:String): EditText = EditText(this).apply {
        hint=label; isFocusable=false; isClickable=true; textSize=14f; setPadding(dp(12),dp(4),dp(12),dp(4)); minHeight=dp(48); background=bg(Color.rgb(247,249,252),dp(12).toFloat(),Color.rgb(225,232,240))
        setCompoundDrawablesWithIntrinsicBounds(0,0,android.R.drawable.ic_menu_my_calendar,0)
        setOnClickListener { chooseDateTime(this) }
    }
    private val jalaliMonths = arrayOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
    private fun gregorianToJalali(gy:Int, gm:Int, gd:Int): IntArray {
        val gdm = intArrayOf(0,31,59,90,120,151,181,212,243,273,304,334)
        val gy2 = if(gm > 2) gy + 1 else gy
        var days = 355666 + 365*gy + (gy2+3)/4 - (gy2+99)/100 + (gy2+399)/400 + gd + gdm[gm-1]
        var jy = -1595 + 33*(days/12053)
        days %= 12053
        jy += 4*(days/1461)
        days %= 1461
        if(days > 365) { jy += (days-1)/365; days = (days-1)%365 }
        val jm = if(days < 186) 1 + days/31 else 7 + (days-186)/30
        val jd = 1 + if(days < 186) days%31 else (days-186)%30
        return intArrayOf(jy,jm,jd)
    }
    private fun isJalaliLeap(year:Int) = year % 33 in setOf(1,5,9,13,17,22,26,30)
    private fun chooseDateTime(target:EditText) {
        val now = Calendar.getInstance()
        val j = gregorianToJalali(now.get(Calendar.YEAR),now.get(Calendar.MONTH)+1,now.get(Calendar.DAY_OF_MONTH))
        val current = target.text.toString().substringBefore(" ").split("/")
        val year = current.getOrNull(0)?.toIntOrNull() ?: j[0]
        val month = current.getOrNull(1)?.toIntOrNull() ?: j[1]
        val day = current.getOrNull(2)?.toIntOrNull() ?: j[2]
        val wrap = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER; setPadding(dp(12),dp(12),dp(12),dp(8)) }
        val y = NumberPicker(this).apply { minValue=1300; maxValue=1500; value=year.coerceIn(1300,1500); wrapSelectorWheel=false }
        val m = NumberPicker(this).apply { minValue=1; maxValue=12; value=month.coerceIn(1,12); displayedValues=jalaliMonths; wrapSelectorWheel=true }
        fun dayLimit(mm:Int, yy:Int) = when(mm) { in 1..6 -> 31; in 7..11 -> 30; else -> if(isJalaliLeap(yy)) 30 else 29 }
        val d = NumberPicker(this).apply { minValue=1; maxValue=dayLimit(m.value,y.value); value=day.coerceIn(1,maxValue); wrapSelectorWheel=true }
        y.setOnValueChangedListener { _,_,v -> d.maxValue=dayLimit(m.value,v); if(d.value>d.maxValue) d.value=d.maxValue }
        m.setOnValueChangedListener { _,_,v -> d.maxValue=dayLimit(v,y.value); if(d.value>d.maxValue) d.value=d.maxValue }
        wrap.addView(d,LinearLayout.LayoutParams(0,dp(150),1f))
        wrap.addView(m,LinearLayout.LayoutParams(0,dp(150),1.25f))
        wrap.addView(y,LinearLayout.LayoutParams(0,dp(150),1f))
        AlertDialog.Builder(this).setTitle("انتخاب تاریخ شمسی").setView(wrap)
            .setPositiveButton("تأیید") { _,_ ->
                val date = String.format(Locale.US,"%04d/%02d/%02d",y.value,m.value,d.value)
                TimePickerDialog(this,{ _,hour,minute ->
                    target.setText(String.format(Locale.US,"%s  %02d:%02d",date,hour,minute))
                },now.get(Calendar.HOUR_OF_DAY),now.get(Calendar.MINUTE),true).show()
            }.setNegativeButton("انصراف",null).show()
    }
    private fun addPersonDialog(person:Person?=null) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),0,dp(18),0) }
        val name=field("نام و نام خانوادگی *").apply { setText(person?.name ?: "") }
        val phone=field("شماره تلفن").apply { setText(person?.phone ?: "") }
        val national=field("کد ملی").apply { setText(person?.nationalId ?: ""); inputType=android.text.InputType.TYPE_CLASS_NUMBER }
        val position=field("سمت / عنوان شغلی").apply { setText(person?.position ?: "") }
        val department=field("واحد سازمانی / محل خدمت").apply { setText(person?.department ?: "") }
        val notes=field("توضیحات تکمیلی").apply { setText(person?.notes ?: ""); minLines=2 }
        listOf(name,phone,national,position,department,notes).forEach { box.addView(it,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(7) }) }
        val dialog=AlertDialog.Builder(this).setTitle(if(person==null) "افزودن فرد" else "ویرایش پرونده فرد").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("ذخیره",null).setNegativeButton("انصراف",null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if(name.text.toString().isBlank()) { toast("نام و نام خانوادگی الزامی است"); return@setOnClickListener }
            try {
                if(person==null) db.addPerson(name.text.toString(),phone.text.toString(),national.text.toString(),position.text.toString(),department.text.toString(),notes.text.toString())
                else db.updatePerson(person.id,name.text.toString(),phone.text.toString(),national.text.toString(),position.text.toString(),department.text.toString(),notes.text.toString())
                dialog.dismiss()
                if(::search.isInitialized) refresh(search.text.toString())
                if(person!=null) peopleScreen()
            } catch(_:Exception) { toast("این نام قبلاً ثبت شده است") }
        } }
        dialog.show()
    }
    private fun peopleScreen() {
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(12),dp(16),dp(10)); setBackgroundColor(Color.rgb(244,247,251)) }
        val header=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(dp(18),dp(16),dp(18),dp(16)); background=bg(navy,dp(20).toFloat()) }
        header.addView(text("پرونده نفرات",22f,Color.WHITE,true),LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Button(this).apply { text="☰"; isAllCaps=false; setTextColor(Color.WHITE); background=bg(Color.TRANSPARENT); setOnClickListener { showDrawer() } })
        root.addView(header)
        root.addView(Button(this).apply { text="＋ افزودن فرد جدید"; isAllCaps=false; setOnClickListener { addPersonDialog() } },LinearLayout.LayoutParams(-1,dp(48)).apply { topMargin=dp(10); bottomMargin=dp(8) })
        val scroll=ScrollView(this)
        val rows=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        db.people().forEach { p ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(15),dp(13),dp(15),dp(13)); background=bg(Color.WHITE,dp(16).toFloat(),Color.rgb(226,233,241)) }
            card.addView(text(p.name,17f,navy,true))
            if(p.position.isNotBlank()) card.addView(text(p.position,13f,accent))
            if(p.phone.isNotBlank()) card.addView(text("تلفن: ${p.phone}",13f))
            if(p.nationalId.isNotBlank()) card.addView(text("کد ملی: ${p.nationalId}",13f))
            if(p.department.isNotBlank()) card.addView(text("واحد: ${p.department}",13f))
            if(p.notes.isNotBlank()) card.addView(text("توضیحات: ${p.notes}",12f,Color.GRAY))
            val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.END }
            actions.addView(Button(this@MainActivity).apply { text="ویرایش پرونده"; isAllCaps=false; setOnClickListener { addPersonDialog(p) } })
            actions.addView(Button(this@MainActivity).apply { text="حذف"; isAllCaps=false; setTextColor(Color.RED); setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setTitle("حذف فرد").setMessage("فرد از فهرست حذف شود؟ وظایف قبلی حفظ می‌شوند.")
                    .setPositiveButton("حذف") { _,_ -> db.deletePerson(p.id); peopleScreen() }.setNegativeButton("انصراف",null).show()
            } })
            card.addView(actions); rows.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(9) })
        }
        if(db.people().isEmpty()) rows.addView(text("هنوز فردی ثبت نشده است",15f,Color.GRAY).apply { gravity=Gravity.CENTER; setPadding(0,dp(40),0,dp(40)) })
        scroll.addView(rows); root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val nav=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
        nav.addView(Button(this).apply { text="خانه"; isAllCaps=false; setOnClickListener { render() } },LinearLayout.LayoutParams(0,dp(48),1f))
        nav.addView(Button(this).apply { text="وظایف"; isAllCaps=false; setOnClickListener { render() } },LinearLayout.LayoutParams(0,dp(48),1f))
        nav.addView(Button(this).apply { text="نفرات"; isAllCaps=false; setOnClickListener { peopleScreen() } },LinearLayout.LayoutParams(0,dp(48),1f))
        root.addView(nav); setContentView(root)
    }
    private fun createBackupFile() {
        val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_TITLE,"TaskManager-Backup.xlsx")
        }
        startActivityForResult(intent,4101)
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=Activity.RESULT_OK) return
        val uri=data?.data ?: return
        if(requestCode==4101) {
            try { writeExcelBackup(uri); toast("فایل پشتیبان Excel ذخیره شد") }
            catch(e:Exception) { toast("خطا در ساخت پشتیبان: ${e.message}") }
        } else if(requestCode==4102) {
            AlertDialog.Builder(this).setTitle("بازیابی اطلاعات")
                .setMessage("اطلاعات فعلی برنامه با اطلاعات فایل جایگزین می‌شود. قبل از ادامه از اطلاعات فعلی پشتیبان بگیر. ادامه می‌دهی؟")
                .setPositiveButton("بله، بازیابی شود") { _,_ ->
                    try { restoreExcelBackup(uri); render(); toast("بازیابی اطلاعات انجام شد") }
                    catch(e:Exception) { toast("خطا در بازیابی: ${e.message}") }
                }.setNegativeButton("انصراف",null).show()
        }
    }
    private fun chooseRestoreFile() {
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" }
        startActivityForResult(intent,4102)
    }
    private fun parseSheet(xml:String):List<List<String>> {
        val parser=android.util.Xml.newPullParser()
        parser.setInput(xml.reader())
        val rows=mutableListOf<List<String>>()
        var row:MutableList<String>?=null
        var cell=StringBuilder()
        var inText=false
        var event=parser.eventType
        while(event!=XmlPullParser.END_DOCUMENT) {
            when(event) {
                XmlPullParser.START_TAG -> when(parser.name) {
                    "row" -> row=mutableListOf()
                    "t" -> { cell=StringBuilder(); inText=true }
                }
                XmlPullParser.TEXT -> if(inText) cell.append(parser.text)
                XmlPullParser.END_TAG -> when(parser.name) {
                    "t" -> inText=false
                    "c" -> row?.add(cell.toString())
                    "row" -> { row?.let { rows.add(it) }; row=null }
                }
            }
            event=parser.next()
        }
        return rows
    }
    private fun restoreExcelBackup(uri:Uri) {
        val entries=mutableMapOf<String,String>()
        contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while(true) {
                    val e=zip.nextEntry ?: break
                    if(e.name.startsWith("xl/worksheets/sheet") && e.name.endsWith(".xml")) entries[e.name]=zip.readBytes().toString(Charsets.UTF_8)
                    zip.closeEntry()
                }
            }
        } ?: throw IllegalStateException("فایل قابل خواندن نیست")
        val p=parseSheet(entries["xl/worksheets/sheet1.xml"] ?: throw IllegalArgumentException("شیت نفرات پیدا نشد"))
        val t=parseSheet(entries["xl/worksheets/sheet2.xml"] ?: throw IllegalArgumentException("شیت وظایف پیدا نشد"))
        val a=parseSheet(entries["xl/worksheets/sheet3.xml"] ?: throw IllegalArgumentException("شیت مسئولیت‌ها پیدا نشد"))
        val st=parseSheet(entries["xl/worksheets/sheet4.xml"] ?: throw IllegalArgumentException("شیت مراحل پیدا نشد"))
        val dbw=db.writableDatabase
        dbw.beginTransaction()
        try {
            dbw.delete("stages",null,null); dbw.delete("assignments",null,null); dbw.delete("tasks",null,null); dbw.delete("people",null,null)
            p.drop(1).forEach { r -> if(r.size>=7 && r[0].isNotBlank()) dbw.insertOrThrow("people",null,ContentValues().apply {
                put("id",r[0].toLong()); put("name",r[1]); put("phone",r[2]); put("national_id",r[3]); put("position",r[4]); put("department",r[5]); put("notes",r[6])
            }) }
            t.drop(1).forEach { r -> if(r.size>=7 && r[0].isNotBlank()) dbw.insertOrThrow("tasks",null,ContentValues().apply {
                put("id",r[0].toLong()); put("title",r[1]); put("description",r[2]); put("letter_no",r[3]); put("start_date",r[4]); put("deadline",r[5]); put("status",r[6])
            }) }
            a.drop(1).forEach { r -> if(r.size>=2 && r[0].isNotBlank() && r[1].isNotBlank()) dbw.insert("assignments",null,ContentValues().apply { put("task_id",r[0].toLong()); put("person_id",r[1].toLong()) }) }
            st.drop(1).forEach { r -> if(r.size>=6 && r[0].isNotBlank()) dbw.insertOrThrow("stages",null,ContentValues().apply {
                put("id",r[0].toLong()); put("task_id",r[1].toLong()); put("description",r[2]); put("letter_no",r[3]); put("stage_date",r[4]); put("status",r[5])
            }) }
            dbw.setTransactionSuccessful()
        } finally { dbw.endTransaction() }
    }
    private fun xmlEscape(v:String):String = v.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;")
    private fun excelColumn(index:Int):String {
        var n=index+1; var out=""
        while(n>0) { val r=(n-1)%26; out=('A'.code+r).toChar()+out; n=(n-1)/26 }
        return out
    }
    private fun sheetXml(rows:List<List<String>>):String {
        val body=rows.mapIndexed { ri,row ->
            val cells=row.mapIndexed { ci,value ->
                val ref=excelColumn(ci)+(ri+1)
                "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(value)}</t></is></c>"
            }.joinToString("")
            "<row r=\"${ri+1}\">$cells</row>"
        }.joinToString("")
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>$body</sheetData></worksheet>"
    }
    private fun writeExcelBackup(uri:Uri) {
        val peopleRows= mutableListOf(listOf("شناسه","نام و نام خانوادگی","شماره تلفن","کد ملی","سمت","واحد سازمانی","توضیحات"))
        db.readableDatabase.rawQuery("SELECT id,name,phone,national_id,position,department,notes FROM people ORDER BY id",null).use { c ->
            while(c.moveToNext()) peopleRows.add((0 until 7).map { i -> c.getString(i) ?: "" })
        }
        val taskRows= mutableListOf(listOf("شناسه وظیفه","عنوان","توضیحات","شماره نامه","تاریخ شروع","مهلت پاسخ","وضعیت"))
        db.readableDatabase.rawQuery("SELECT id,title,description,letter_no,start_date,deadline,status FROM tasks ORDER BY id",null).use { c ->
            while(c.moveToNext()) taskRows.add((0 until 7).map { i -> c.getString(i) ?: "" })
        }
        val assignmentRows= mutableListOf(listOf("شناسه وظیفه","شناسه فرد","نام فرد"))
        db.readableDatabase.rawQuery("SELECT a.task_id,a.person_id,p.name FROM assignments a LEFT JOIN people p ON p.id=a.person_id ORDER BY a.task_id,a.person_id",null).use { c ->
            while(c.moveToNext()) assignmentRows.add((0..2).map { i -> c.getString(i) ?: "" })
        }
        val stageRows= mutableListOf(listOf("شناسه مرحله","شناسه وظیفه","شرح مرحله","شماره نامه","تاریخ و ساعت","وضعیت"))
        db.readableDatabase.rawQuery("SELECT id,task_id,description,letter_no,stage_date,status FROM stages ORDER BY task_id,id",null).use { c ->
            while(c.moveToNext()) stageRows.add((0..5).map { i -> c.getString(i) ?: "" })
        }
        val sheets=listOf("نفرات","وظایف","مسئولیت‌ها","مراحل")
        val allRows=listOf(peopleRows,taskRows,assignmentRows,stageRows)
        contentResolver.openOutputStream(uri)?.use { raw ->
            ZipOutputStream(raw).use { zip ->
                fun entry(path:String,content:String) { zip.putNextEntry(ZipEntry(path)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry() }
                entry("[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"+(1..4).joinToString("") { "<Override PartName=\"/xl/worksheets/sheet$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }+"</Types>")
                entry("_rels/.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
                entry("xl/workbook.xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>"+sheets.mapIndexed { i,n -> "<sheet name=\"$n\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"/>" }.joinToString("")+"</sheets></workbook>")
                entry("xl/_rels/workbook.xml.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"+(1..4).joinToString("") { "<Relationship Id=\"rId$it\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet$it.xml\"/>" }+"</Relationships>")
                allRows.forEachIndexed { i,rows -> entry("xl/worksheets/sheet${i+1}.xml",sheetXml(rows)) }
            }
        } ?: throw IllegalStateException("امکان نوشتن فایل وجود ندارد")
    }
    private fun showDrawer() {
        val choices=arrayOf("خانه و وظایف","نفرات","پشتیبان‌گیری Excel","بازیابی از Excel","تنظیمات")
        AlertDialog.Builder(this).setTitle("منوی برنامه").setItems(choices) { _,which ->
            when(which) { 0->render(); 1->peopleScreen(); 2->createBackupFile(); 3->chooseRestoreFile(); else->toast("تنظیمات در نسخه بعدی") }
        }.show()
    }
    private fun addTaskDialog() {
        val people=db.people()
        if(people.isEmpty()) { toast("ابتدا حداقل یک فرد تعریف کن"); return }
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),0,dp(18),0) }
        val title=field("عنوان وظیفه *"); val desc=field("توضیحات"); val letter=field("شماره نامه")
        val start=dateTimeField("انتخاب تاریخ و ساعت شروع")
        val deadline=dateTimeField("انتخاب مهلت نهایی پاسخ")
        val status=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,statuses.toList()) }
        listOf(title,desc,letter,start,deadline).forEach { box.addView(it) }
        box.addView(text("وضعیت",13f,navy,true)); box.addView(status)
        val checks=mutableListOf<Pair<Long,CheckBox>>()
        box.addView(text("مسئولان وظیفه",13f,navy,true).apply { setPadding(0,dp(12),0,0) })
        people.forEach { p -> val cb=CheckBox(this).apply { text=p.name }; checks.add(p.id to cb); box.addView(cb) }
        val scroll=ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle("ثبت وظیفه جدید").setView(scroll)
            .setPositiveButton("ذخیره",null).setNegativeButton("انصراف",null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        if(title.text.toString().isBlank()) { toast("عنوان وظیفه الزامی است"); return@setOnClickListener }
                        val selected=checks.filter { it.second.isChecked }.map { it.first }
                        if(selected.isEmpty()) { toast("حداقل یک مسئول انتخاب کن"); return@setOnClickListener }
                        db.addTask(title.text.toString(),desc.text.toString(),letter.text.toString(),start.text.toString(),deadline.text.toString(),status.selectedItem.toString(),selected)
                        dialog.dismiss(); refresh(search.text.toString())
                    }
                }
                dialog.show()
            }
    }
    private fun taskDetails(t:TaskItem) {
        val stageItems=db.stages(t.id)
        val stageTexts=if(stageItems.isEmpty()) "هنوز مرحله‌ای ثبت نشده" else stageItems.mapIndexed { index, stage ->
            "${index+1}. ${stage.description}\nشماره نامه: ${stage.letterNo}\nتاریخ و ساعت: ${stage.date}\nوضعیت: ${stage.status}"
        }.joinToString("\n\n")
        val message="عنوان: ${t.title}\nتوضیحات: ${t.description}\nشماره نامه: ${t.letterNo}\nتاریخ شروع: ${t.startDate}\nمهلت پاسخ: ${t.deadline}\nوضعیت: ${t.status}\nمسئولان: ${t.people}\n\nمراحل:\n"+stageTexts
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(8),dp(20),dp(4)) }
        box.addView(TextView(this).apply { text=message; textSize=15f; setTextColor(navy) })
        val dialog=AlertDialog.Builder(this).setTitle("جزئیات وظیفه").setView(ScrollView(this).apply { addView(box) }).create()
        dialog.setButton(AlertDialog.BUTTON_POSITIVE,"ویرایش") { _,_ -> editTaskDialog(t) }
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL,"مدیریت مراحل") { _,_ -> manageStagesDialog(t) }
        dialog.setButton(AlertDialog.BUTTON_NEGATIVE,"بستن",android.content.DialogInterface.OnClickListener { _, _ -> })
        dialog.setOnShowListener {
            val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER; setPadding(dp(12),0,dp(12),dp(8)) }
            val statusButton=Button(this).apply {
                text=if(t.status=="انجام‌شده") "بازگشت به جاری" else "اتمام وظیفه"
                setOnClickListener {
                    db.writableDatabase.execSQL("UPDATE tasks SET status=? WHERE id=?", arrayOf(if(t.status=="انجام‌شده") "در حال انجام" else "انجام‌شده",t.id))
                    dialog.dismiss(); refresh(search.text.toString())
                }
            }
            val deleteButton=Button(this).apply {
                text="حذف وظیفه"; setTextColor(Color.rgb(180,45,55))
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("تأیید حذف وظیفه")
                        .setMessage("آیا مطمئن هستی که می‌خواهی «${t.title}» را حذف کنی؟ تمام مراحل و ارتباط مسئولان این وظیفه نیز حذف می‌شوند. این کار قابل بازگشت نیست.")
                        .setPositiveButton("بله، حذف شود") { _,_ ->
                            db.deleteTask(t.id); dialog.dismiss(); refresh(search.text.toString()); toast("وظیفه حذف شد")
                        }
                        .setNegativeButton("انصراف",null).show()
                }
            }
            actions.addView(statusButton,LinearLayout.LayoutParams(0,-2,1f))
            actions.addView(deleteButton,LinearLayout.LayoutParams(0,-2,1f))
            box.addView(actions)
        }
        dialog.show()
    }
    private fun editTaskDialog(t:TaskItem) {
        val people=db.people()
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),0,dp(18),0) }
        val title=field("عنوان وظیفه *").apply { setText(t.title) }
        val desc=field("توضیحات").apply { setText(t.description) }
        val letter=field("شماره نامه").apply { setText(t.letterNo) }
        val start=dateTimeField("انتخاب تاریخ و ساعت شروع").apply { setText(t.startDate) }
        val deadline=dateTimeField("انتخاب مهلت نهایی پاسخ").apply { setText(t.deadline) }
        val status=Spinner(this).apply {
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,statuses.toList())
            setSelection(statuses.indexOf(t.status).coerceAtLeast(0))
        }
        listOf(title,desc,letter,start,deadline).forEach { box.addView(it) }
        box.addView(text("وضعیت",13f,navy,true)); box.addView(status)
        val assigned=db.assignedPeople(t.id)
        val checks=mutableListOf<Pair<Long,CheckBox>>()
        box.addView(text("مسئولان وظیفه",13f,navy,true).apply { setPadding(0,dp(12),0,0) })
        people.forEach { p ->
            val cb=CheckBox(this).apply { text=p.name; isChecked=assigned.contains(p.id) }
            checks.add(p.id to cb); box.addView(cb)
        }
        val scroll=ScrollView(this).apply { addView(box) }
        val dialog=AlertDialog.Builder(this).setTitle("ویرایش وظیفه").setView(scroll)
            .setPositiveButton("ذخیره تغییرات",null).setNegativeButton("انصراف",null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if(title.text.toString().isBlank()) { toast("عنوان وظیفه الزامی است"); return@setOnClickListener }
                val selected=checks.filter { it.second.isChecked }.map { it.first }
                if(selected.isEmpty()) { toast("حداقل یک مسئول انتخاب کن"); return@setOnClickListener }
                db.updateTask(t.id,title.text.toString(),desc.text.toString(),letter.text.toString(),start.text.toString(),deadline.text.toString(),status.selectedItem.toString(),selected)
                dialog.dismiss(); refresh(search.text.toString()); toast("تغییرات ذخیره شد")
            }
        }
        dialog.show()
    }
    private fun manageStagesDialog(t:TaskItem) {
        val stages=db.stages(t.id)
        val labels=stages.mapIndexed { i, stage -> "${i+1}. ${stage.description} • ${stage.status}" }.toTypedArray()
        val b=AlertDialog.Builder(this).setTitle("مدیریت مراحل")
        if(stages.isEmpty()) b.setMessage("هنوز مرحله‌ای ثبت نشده است.")
        else b.setItems(labels) { _,which -> stageActionsDialog(t,stages[which]) }
        b.setPositiveButton("＋ افزودن مرحله") { _,_ -> addStageDialog(t) }.setNegativeButton("بستن",null).show()
    }
    private fun stageActionsDialog(t:TaskItem, stage:StageItem) {
        AlertDialog.Builder(this).setTitle("مرحله").setItems(arrayOf("ویرایش مرحله","حذف مرحله")) { _,which ->
            if(which==0) editStageDialog(t,stage) else AlertDialog.Builder(this).setTitle("حذف مرحله")
                .setMessage("آیا از حذف این مرحله مطمئن هستی؟").setPositiveButton("حذف") { _,_ ->
                    db.deleteStage(stage.id); taskDetails(t); toast("مرحله حذف شد")
                }.setNegativeButton("انصراف",null).show()
        }.setNegativeButton("انصراف",null).show()
    }
    private fun editStageDialog(t:TaskItem, stage:StageItem) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),0,dp(18),0) }
        val desc=field("شرح مرحله").apply { setText(stage.description) }
        val letter=field("شماره نامه").apply { setText(stage.letterNo) }
        val date=dateTimeField("انتخاب تاریخ و ساعت مرحله").apply { setText(stage.date) }
        val status=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,statuses.toList()); setSelection(statuses.indexOf(stage.status).coerceAtLeast(0)) }
        box.addView(desc); box.addView(letter); box.addView(date); box.addView(text("وضعیت مرحله",13f,navy,true)); box.addView(status)
        val dialog=AlertDialog.Builder(this).setTitle("ویرایش مرحله").setView(box).setPositiveButton("ذخیره تغییرات",null).setNegativeButton("انصراف",null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if(desc.text.toString().isBlank()) { toast("شرح مرحله را وارد کن"); return@setOnClickListener }
            db.updateStage(stage.id,desc.text.toString(),letter.text.toString(),date.text.toString(),status.selectedItem.toString())
            dialog.dismiss(); taskDetails(t); toast("مرحله ویرایش شد")
        } }
        dialog.show()
    }
    private fun addStageDialog(t:TaskItem) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),0,dp(18),0) }
        val desc=field("شرح مرحله"); val letter=field("شماره نامه"); val date=dateTimeField("انتخاب تاریخ و ساعت مرحله")
        val status=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,statuses.toList()) }
        box.addView(desc); box.addView(letter); box.addView(date); box.addView(status)
        AlertDialog.Builder(this).setTitle("افزودن مرحله").setView(box)
            .setPositiveButton("ذخیره") { _,_ ->
                if(desc.text.toString().isNotBlank()) { db.addStage(t.id,desc.text.toString(),letter.text.toString(),date.text.toString(),status.selectedItem.toString()); taskDetails(t) }
                else toast("شرح مرحله را وارد کن")
            }.setNegativeButton("انصراف",null).show()
    }
    private fun toast(msg:String) { Toast.makeText(this,msg,Toast.LENGTH_SHORT).show() }
}
