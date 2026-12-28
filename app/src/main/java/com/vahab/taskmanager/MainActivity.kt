package com.vahab.taskmanager

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Person(val id: Long, val name: String)
data class TaskItem(val id: Long, val title: String, val description: String, val letterNo: String, val startDate: String, val deadline: String, val status: String, val people: String)

class Db(context: android.content.Context) : SQLiteOpenHelper(context, "tasks.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE)")
        db.execSQL("CREATE TABLE tasks(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, description TEXT, letter_no TEXT, start_date TEXT, deadline TEXT, status TEXT)")
        db.execSQL("CREATE TABLE assignments(task_id INTEGER, person_id INTEGER, PRIMARY KEY(task_id, person_id))")
        db.execSQL("CREATE TABLE stages(id INTEGER PRIMARY KEY AUTOINCREMENT, task_id INTEGER, description TEXT, letter_no TEXT, stage_date TEXT, status TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun addPerson(name: String) { writableDatabase.insertOrThrow("people", null, ContentValues().apply { put("name", name.trim()) }) }
    fun people(): List<Person> {
        val out = mutableListOf<Person>()
        readableDatabase.rawQuery("SELECT id,name FROM people ORDER BY name", null).use { c -> while(c.moveToNext()) out.add(Person(c.getLong(0), c.getString(1))) }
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
    fun stages(taskId:Long): List<String> {
        val out=mutableListOf<String>()
        readableDatabase.rawQuery("SELECT description,letter_no,stage_date,status FROM stages WHERE task_id=? ORDER BY id", arrayOf(taskId.toString())).use { c ->
            while(c.moveToNext()) out.add("شرح: ${c.getString(0)}\nشماره نامه: ${c.getString(1)}\nتاریخ: ${c.getString(2)}\nوضعیت: ${c.getString(3)}")
        }
        return out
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
    private val statuses = arrayOf("جدید","در حال انجام","در انتظار پاسخ","انجام‌شده","متوقف‌شده")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db=Db(this)
        render()
    }
    private fun render() {
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,20,20,12) }
        val title=TextView(this).apply { text="مدیریت وظایف"; textSize=25f; gravity=Gravity.CENTER; setPadding(0,8,0,18) }
        root.addView(title)
        val buttons=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply { text="افزودن فرد"; setOnClickListener { addPersonDialog() } }, LinearLayout.LayoutParams(0,-2,1f))
        buttons.addView(Button(this).apply { text="وظیفه جدید"; setOnClickListener { addTaskDialog() } }, LinearLayout.LayoutParams(0,-2,1f))
        root.addView(buttons)
        search=EditText(this).apply { hint="جستجو: نام فرد، عنوان یا شماره نامه"; isSingleLine = true }
        root.addView(search)
        val sc=ScrollView(this)
        list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        sc.addView(list)
        root.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        search.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?, start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?, start:Int,before:Int,count:Int) { refresh(s?.toString() ?: "") }
            override fun afterTextChanged(s:Editable?) {}
        })
        refresh()
    }
    private fun refresh(q:String="") {
        list.removeAllViews()
        val items=db.tasks(q)
        if(items.isEmpty()) list.addView(TextView(this).apply { text="هنوز وظیفه‌ای ثبت نشده است"; textSize=16f; gravity=Gravity.CENTER; setPadding(8,40,8,8) })
        items.forEach { t ->
            val card=TextView(this).apply {
                text="◆ ${t.title}\nمسئول: ${t.people}\nشماره نامه: ${t.letterNo}\nمهلت پاسخ: ${t.deadline}\nوضعیت: ${t.status}\n\nبرای مشاهده مراحل لمس کنید"
                textSize=16f; setPadding(14,14,14,14); setBackgroundResource(android.R.drawable.dialog_holo_light_frame)
                setOnClickListener { taskDetails(t) }
            }
            list.addView(card,LinearLayout.LayoutParams(-1,-2).apply { setMargins(0,8,0,8) })
        }
    }
    private fun field(hintText:String): EditText = EditText(this).apply { hint=hintText }
    private fun addPersonDialog() {
        val input=field("نام و نام خانوادگی")
        AlertDialog.Builder(this).setTitle("افزودن فرد").setView(input)
            .setPositiveButton("ذخیره") { _,_ ->
                val name=input.text.toString().trim()
                if(name.isNotEmpty()) try { db.addPerson(name); refresh() } catch (_:Exception) { toast("این فرد قبلاً ثبت شده است") }
            }.setNegativeButton("انصراف",null).show()
    }
    private fun addTaskDialog() {
        val people=db.people()
        if(people.isEmpty()) { toast("ابتدا حداقل یک فرد تعریف کن"); return }
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,0,20,0) }
        val title=field("عنوان وظیفه *"); val desc=field("توضیحات"); val letter=field("شماره نامه")
        val start=field("تاریخ شروع (مثلاً 1405/10/08)")
        val deadline=field("مهلت نهایی پاسخ (مثلاً 1405/10/20)")
        val status=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,statuses.toList()) }
        box.addView(title); box.addView(desc); box.addView(letter); box.addView(start); box.addView(deadline); box.addView(TextView(this).apply { text="وضعیت" }); box.addView(status)
        val checks=mutableListOf<Pair<Long,CheckBox>>()
        box.addView(TextView(this).apply { text="مسئولان وظیفه" })
        people.forEach { p -> val cb=CheckBox(this).apply { text=p.name }; checks.add(p.id to cb); box.addView(cb) }
        val scroll=ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle("وظیفه جدید").setView(scroll)
            .setPositiveButton("ذخیره",null).setNegativeButton("انصراف",null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        if(title.text.toString().isBlank()) { toast("عنوان وظیفه الزامی است"); return@setOnClickListener }
                        val selected=checks.filter { it.second.isChecked }.map { it.first }
                        if(selected.isEmpty()) { toast("حداقل یک مسئول انتخاب کن"); return@setOnClickListener }
                        db.addTask(title.text.toString(),desc.text.toString(),letter.text.toString(),start.text.toString(),deadline.text.toString(),status.selectedItem.toString(),selected)
                        dialog.dismiss(); refresh()
                    }
                }
                dialog.show()
            }
    }
    private fun taskDetails(t:TaskItem) {
        val stageTexts=db.stages(t.id)
        val message="عنوان: ${t.title}\nتوضیحات: ${t.description}\nشماره نامه: ${t.letterNo}\nتاریخ شروع: ${t.startDate}\nمهلت پاسخ: ${t.deadline}\nوضعیت: ${t.status}\nمسئولان: ${t.people}\n\nمراحل:\n"+if(stageTexts.isEmpty()) "هنوز مرحله‌ای ثبت نشده" else stageTexts.joinToString("\n\n")
        AlertDialog.Builder(this).setTitle("جزئیات وظیفه").setMessage(message)
            .setPositiveButton("افزودن مرحله") { _,_ -> addStageDialog(t) }
            .setNegativeButton("بستن",null).show()
    }
    private fun addStageDialog(t:TaskItem) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,0,20,0) }
        val desc=field("شرح مرحله"); val letter=field("شماره نامه"); val date=field("تاریخ مرحله (مثلاً 1405/10/08)")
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
