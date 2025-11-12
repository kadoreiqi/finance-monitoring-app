package com.example.financemonitoring2

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

class MainActivity : Activity() {
    private val extraMovements = mutableListOf<ExtraMovement>()
    private lateinit var chartView: BalanceChartView
    private lateinit var chartViewFullscreen: BalanceChartView
    private lateinit var movementListView: TextView
    private lateinit var lowestBalanceView: TextView
    private lateinit var lowestBalanceDateView: TextView
    private lateinit var movementSpinner: Spinner
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var normalLayout: LinearLayout
    private lateinit var fullscreenLayout: View
    private lateinit var fabMenu: Button
    private lateinit var fabMenuLayout: LinearLayout
    private var isFullscreen = false
    private var currentBalances: List<Double> = emptyList()
    private var isFabMenuVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layoutId = resources.getIdentifier("activity_main", "layout", packageName)
        setContentView(layoutId)

        chartView = findViewById<BalanceChartView>(resources.getIdentifier("balance_chart", "id", packageName))
        chartViewFullscreen = findViewById<BalanceChartView>(resources.getIdentifier("balance_chart_fullscreen", "id", packageName))
        movementListView = findViewById<TextView>(resources.getIdentifier("movement_list", "id", packageName))
        lowestBalanceView = findViewById<TextView>(resources.getIdentifier("lowest_balance_view", "id", packageName))
        lowestBalanceDateView = findViewById<TextView>(resources.getIdentifier("lowest_balance_date_view", "id", packageName))
        movementSpinner = findViewById<Spinner>(resources.getIdentifier("movement_spinner", "id", packageName))
        normalLayout = findViewById<LinearLayout>(resources.getIdentifier("normal_layout", "id", packageName))
        fullscreenLayout = findViewById<View>(resources.getIdentifier("fullscreen_layout", "id", packageName))
        fabMenu = findViewById<Button>(resources.getIdentifier("fab_menu", "id", packageName))
        fabMenuLayout = findViewById<LinearLayout>(resources.getIdentifier("fab_menu_layout", "id", packageName))
        adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, mutableListOf("Select Movement"))
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        movementSpinner.adapter = adapter

        loadData()
        setupInputs()

        // Restore fullscreen state (default to true for first launch)
        isFullscreen = savedInstanceState?.getBoolean("isFullscreen", true) ?: true
        isFabMenuVisible = savedInstanceState?.getBoolean("isFabMenuVisible", false) ?: false

        // Set UI based on isFullscreen
        if (isFullscreen) {
            normalLayout.visibility = View.GONE
            fullscreenLayout.visibility = View.VISIBLE
            fabMenu.visibility = View.VISIBLE
            fabMenuLayout.visibility = if (isFabMenuVisible) View.VISIBLE else View.GONE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            normalLayout.visibility = View.VISIBLE
            fullscreenLayout.visibility = View.GONE
            fabMenu.visibility = View.GONE
            fabMenuLayout.visibility = View.GONE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            normalLayout.requestLayout()
            normalLayout.invalidate()
            chartView.post {
                chartView.requestLayout()
                chartView.invalidate()
                Log.d("FinanceMonitor", "Non-fullscreen chart forced layout, size: ${chartView.width}x${chartView.height}")
            }
        }

        // Calculate balance on startup
        Handler(Looper.getMainLooper()).postDelayed({
            val prefs = getSharedPreferences("FinanceMonitorPrefs", Context.MODE_PRIVATE)
            val foodExpense = prefs.getString("food_expense", "0.0")?.toDoubleOrNull() ?: 0.0
            val allianceBalance = prefs.getString("alliance_balance", "0.0")?.toDoubleOrNull() ?: 0.0
            val cimbBalance = prefs.getString("cimb_balance", "0.0")?.toDoubleOrNull() ?: 0.0
            val rhbBalance = prefs.getString("rhb_balance", "0.0")?.toDoubleOrNull() ?: 0.0
            val months = prefs.getString("months", "1")?.toIntOrNull() ?: 1

            if (months <= 0) {
                Log.d("FinanceMonitor", "Invalid months ($months) on startup, skipping calculation")
                Toast.makeText(this, "Invalid months in saved data, please set in normal mode", Toast.LENGTH_SHORT).show()
            } else {
                val (balances, lowestBalance, lowestBalanceDate) = calculateBalance(foodExpense, allianceBalance, cimbBalance, rhbBalance, months)
                currentBalances = balances
                chartView.setBalances(currentBalances)
                chartView.requestLayout()
                chartView.invalidate()
                chartViewFullscreen.setBalances(currentBalances)
                if (isFullscreen && (chartViewFullscreen.width == 0 || chartViewFullscreen.height == 0)) {
                    fullscreenLayout.requestLayout()
                    fullscreenLayout.invalidate()
                    Log.d("FinanceMonitor", "Forced fullscreen layout due to invalid size")
                }
                chartViewFullscreen.requestLayout()
                chartViewFullscreen.invalidate()
                lowestBalanceView.text = getString(
                    resources.getIdentifier("lowest_balance", "string", packageName),
                    lowestBalance
                )
                lowestBalanceDateView.text = getString(
                    resources.getIdentifier("lowest_balance_date", "string", packageName),
                    lowestBalanceDate?.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) ?: "N/A"
                )
                Log.d("FinanceMonitor", "Startup: Calculated ${currentBalances.size} balances, lowest: $lowestBalance on $lowestBalanceDate, fullscreen: $isFullscreen, normal chart size: ${chartView.width}x${chartView.height}, fullscreen chart size: ${chartViewFullscreen.width}x${chartViewFullscreen.height}")
            }
        }, 300)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("isFullscreen", isFullscreen)
        outState.putBoolean("isFabMenuVisible", isFabMenuVisible)
    }

    override fun onPause() {
        super.onPause()
        saveData()
    }

    private fun setupInputs() {
        val foodExpenseInput = findViewById<EditText>(
            resources.getIdentifier("food_expense_input", "id", packageName)
        )
        val allianceBalanceInput = findViewById<EditText>(
            resources.getIdentifier("alliance_balance_input", "id", packageName)
        )
        val cimbBalanceInput = findViewById<EditText>(
            resources.getIdentifier("cimb_balance_input", "id", packageName)
        )
        val rhbBalanceInput = findViewById<EditText>(
            resources.getIdentifier("rhb_balance_input", "id", packageName)
        )
        val monthsInput = findViewById<EditText>(
            resources.getIdentifier("months_input", "id", packageName)
        )
        val extraDateInput = findViewById<EditText>(
            resources.getIdentifier("extra_date_input", "id", packageName)
        )
        val selectDateButton = findViewById<Button>(
            resources.getIdentifier("select_date_button", "id", packageName)
        )
        val extraDescInput = findViewById<EditText>(
            resources.getIdentifier("extra_desc_input", "id", packageName)
        )
        val extraAmountInput = findViewById<EditText>(
            resources.getIdentifier("extra_amount_input", "id", packageName)
        )
        val recurringCheckbox = findViewById<CheckBox>(
            resources.getIdentifier("recurring_checkbox", "id", packageName)
        )
        val calculateButton = findViewById<Button>(
            resources.getIdentifier("calculate_button", "id", packageName)
        )
        val addExtraButton = findViewById<Button>(
            resources.getIdentifier("add_extra_button", "id", packageName)
        )
        val removeExtraButton = findViewById<Button>(
            resources.getIdentifier("remove_extra_button", "id", packageName)
        )
        val toggleFullscreenButton = findViewById<Button>(
            resources.getIdentifier("toggle_fullscreen_button", "id", packageName)
        )
        val exitFullscreenButton = findViewById<Button>(
            resources.getIdentifier("exit_fullscreen_button", "id", packageName)
        )
        val calculateButtonFullscreen = findViewById<Button>(
            resources.getIdentifier("calculate_button_fullscreen", "id", packageName)
        )

        // Load saved inputs
        val prefs = getSharedPreferences("FinanceMonitorPrefs", Context.MODE_PRIVATE)
        foodExpenseInput.setText(prefs.getString("food_expense", "0.0"))
        allianceBalanceInput.setText(prefs.getString("alliance_balance", "0.0"))
        cimbBalanceInput.setText(prefs.getString("cimb_balance", "0.0"))
        rhbBalanceInput.setText(prefs.getString("rhb_balance", "0.0"))
        monthsInput.setText(prefs.getString("months", "1"))

        // Update movement list when months change
        monthsInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updateMovementList()
                Log.d("FinanceMonitor", "Prediction period changed, updated movement list")
            }
        })

        // Date picker for extra movement date
        selectDateButton.setOnClickListener {
            val currentDateStr = extraDateInput.text.toString()
            val initialDate = try {
                LocalDate.parse(currentDateStr, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
            } catch (e: DateTimeParseException) {
                LocalDate.now()
            }
            val year = initialDate.year
            val month = initialDate.monthValue - 1 // DatePickerDialog uses 0-based months
            val day = initialDate.dayOfMonth

            val datePickerDialog = DatePickerDialog(
                this,
                { _, selectedYear, selectedMonth, selectedDay ->
                    val selectedDate = LocalDate.of(selectedYear, selectedMonth + 1, selectedDay)
                    extraDateInput.setText(selectedDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
                    Log.d("FinanceMonitor", "Date selected: ${extraDateInput.text}")
                },
                year,
                month,
                day
            )
            datePickerDialog.show()
        }

        calculateButton.setOnClickListener {
            val foodExpense = foodExpenseInput.text.toString().toDoubleOrNull() ?: 0.0
            val allianceBalance = allianceBalanceInput.text.toString().toDoubleOrNull() ?: 0.0
            val cimbBalance = cimbBalanceInput.text.toString().toDoubleOrNull() ?: 0.0
            val rhbBalance = rhbBalanceInput.text.toString().toDoubleOrNull() ?: 0.0
            val months = monthsInput.text.toString().toIntOrNull() ?: 1

            if (months <= 0) {
                Toast.makeText(this, "Please enter a valid number of months", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val (balances, lowestBalance, lowestBalanceDate) = calculateBalance(foodExpense, allianceBalance, cimbBalance, rhbBalance, months)
            currentBalances = balances
            chartView.setBalances(currentBalances)
            chartView.post {
                chartView.requestLayout()
                chartView.invalidate()
                Log.d("FinanceMonitor", "Calculate: Non-fullscreen chart forced layout, size: ${chartView.width}x${chartView.height}")
            }
            chartViewFullscreen.setBalances(currentBalances)
            chartViewFullscreen.requestLayout()
            chartViewFullscreen.invalidate()
            lowestBalanceView.text = getString(
                resources.getIdentifier("lowest_balance", "string", packageName),
                lowestBalance
            )
            lowestBalanceDateView.text = getString(
                resources.getIdentifier("lowest_balance_date", "string", packageName),
                lowestBalanceDate?.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) ?: "N/A"
            )
            updateMovementList()
            Log.d("FinanceMonitor", "Calculated ${currentBalances.size} balances, lowest: $lowestBalance on $lowestBalanceDate (normal mode)")
        }

        calculateButtonFullscreen.setOnClickListener {
            val prefs = getSharedPreferences("FinanceMonitorPrefs", Context.MODE_PRIVATE)
            val foodExpense = prefs.getString("food_expense", "0.0")?.toDoubleOrNull() ?: 0.0
            val allianceBalance = prefs.getString("alliance_balance", "0.0")?.toDoubleOrNull() ?: 0.0
            val cimbBalance = prefs.getString("cimb_balance", "0.0")?.toDoubleOrNull() ?: 0.0
            val rhbBalance = prefs.getString("rhb_balance", "0.0")?.toDoubleOrNull() ?: 0.0
            val months = prefs.getString("months", "1")?.toIntOrNull() ?: 1

            if (months <= 0) {
                Toast.makeText(this, "Please enter a valid number of months in normal mode", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val (balances, lowestBalance, lowestBalanceDate) = calculateBalance(foodExpense, allianceBalance, cimbBalance, rhbBalance, months)
            currentBalances = balances
            chartView.setBalances(currentBalances)
            chartView.post {
                chartView.requestLayout()
                chartView.invalidate()
                Log.d("FinanceMonitor", "Calculate Fullscreen: Non-fullscreen chart forced layout, size: ${chartView.width}x${chartView.height}")
            }
            chartViewFullscreen.setBalances(currentBalances)
            chartViewFullscreen.requestLayout()
            chartViewFullscreen.invalidate()
            lowestBalanceView.text = getString(
                resources.getIdentifier("lowest_balance", "string", packageName),
                lowestBalance
            )
            lowestBalanceDateView.text = getString(
                resources.getIdentifier("lowest_balance_date", "string", packageName),
                lowestBalanceDate?.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) ?: "N/A"
            )
            updateMovementList()
            Log.d("FinanceMonitor", "Calculated ${currentBalances.size} balances, lowest: $lowestBalance on $lowestBalanceDate (fullscreen mode)")
        }

        addExtraButton.setOnClickListener {
            val dateStr = extraDateInput.text.toString()
            val desc = extraDescInput.text.toString()
            val amount = extraAmountInput.text.toString().toDoubleOrNull() ?: 0.0
            val isRecurring = recurringCheckbox.isChecked

            if (dateStr.isEmpty() || desc.isEmpty()) {
                Toast.makeText(this, "Please enter date and description", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            try {
                val date = LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                extraMovements.add(ExtraMovement(date, desc, amount, isRecurring, mutableListOf()))
                extraDateInput.text?.clear()
                extraDescInput.text?.clear()
                extraAmountInput.text?.clear()
                recurringCheckbox.isChecked = false
                updateMovementList()
                Toast.makeText(this, "Extra movement added", Toast.LENGTH_SHORT).show()
            } catch (e: DateTimeParseException) {
                Toast.makeText(this, "Invalid date format. Use yyyy-MM-dd", Toast.LENGTH_SHORT).show()
            }
        }

        removeExtraButton.setOnClickListener {
            val selected = movementSpinner.selectedItem?.toString()
            if (selected == null || selected == "Select Movement") {
                Toast.makeText(this, "Please select a movement to remove", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val regex = Regex("(.*) on (\\d{4}-\\d{2}-\\d{2})")
            val match = regex.matchEntire(selected)
            if (match == null) {
                Toast.makeText(this, "Invalid movement selection", Toast.LENGTH_SHORT).show()
                Log.e("FinanceMonitor", "Invalid movement selection: $selected")
                return@setOnClickListener
            }

            val desc = match.groupValues[1]
            val dateStr = match.groupValues[2]
            try {
                val date = LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                val months = findViewById<EditText>(
                    resources.getIdentifier("months_input", "id", packageName)
                ).text.toString().toIntOrNull() ?: 1
                val endDate = LocalDate.now().plusMonths(months.toLong())
                if (date.isAfter(endDate)) {
                    Toast.makeText(this, "Selected date is outside prediction period", Toast.LENGTH_SHORT).show()
                    Log.w("FinanceMonitor", "Attempted to remove movement outside prediction period: $date")
                    return@setOnClickListener
                }
                val movement = extraMovements.find { it.description == desc && (it.date == date || it.isRecurring) }
                if (movement == null) {
                    Toast.makeText(this, "Selected movement not found", Toast.LENGTH_SHORT).show()
                    Log.e("FinanceMonitor", "Movement not found: $desc on $date")
                    return@setOnClickListener
                }

                if (movement.isRecurring) {
                    AlertDialog.Builder(this)
                        .setTitle("Remove Movement")
                        .setMessage("Do you want to remove this instance or the entire recurring movement?")
                        .setPositiveButton("Remove Instance") { _, _ ->
                            movement.excludedDates.add(date)
                            Log.d("FinanceMonitor", "Excluded $date from recurring movement: $desc")
                            updateMovementList()
                            recalculateBalances()
                            Toast.makeText(this, "Movement instance removed", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Remove Entire Movement") { _, _ ->
                            extraMovements.remove(movement)
                            Log.d("FinanceMonitor", "Removed entire recurring movement: $desc")
                            updateMovementList()
                            recalculateBalances()
                            Toast.makeText(this, "Entire recurring movement removed", Toast.LENGTH_SHORT).show()
                        }
                        .setNeutralButton("Cancel", null)
                        .show()
                } else if (movement.date == date) {
                    extraMovements.remove(movement)
                    Log.d("FinanceMonitor", "Removed non-recurring movement: $desc on $date")
                    updateMovementList()
                    recalculateBalances()
                    Toast.makeText(this, "Movement instance removed", Toast.LENGTH_SHORT).show()
                }
            } catch (e: DateTimeParseException) {
                Toast.makeText(this, "Invalid date format in selection", Toast.LENGTH_SHORT).show()
                Log.e("FinanceMonitor", "Date parse error: $dateStr, error: ${e.message}")
            } catch (e: Exception) {
                Toast.makeText(this, "Error removing movement", Toast.LENGTH_SHORT).show()
                Log.e("FinanceMonitor", "Unexpected error removing movement: ${e.message}")
            }
        }

        toggleFullscreenButton.setOnClickListener {
            isFullscreen = true
            normalLayout.visibility = View.GONE
            fullscreenLayout.visibility = View.VISIBLE
            fabMenu.visibility = View.VISIBLE
            fabMenuLayout.visibility = if (isFabMenuVisible) View.VISIBLE else View.GONE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Handler(Looper.getMainLooper()).postDelayed({
                if (chartViewFullscreen.width == 0 || chartViewFullscreen.height == 0) {
                    fullscreenLayout.requestLayout()
                    fullscreenLayout.invalidate()
                    Log.d("FinanceMonitor", "Forced fullscreen layout due to invalid size")
                }
                chartViewFullscreen.setBalances(currentBalances)
                chartViewFullscreen.requestLayout()
                chartViewFullscreen.invalidate()
                Log.d("FinanceMonitor", "Toggled to fullscreen, balances: ${currentBalances.size}, width: ${chartViewFullscreen.width}")
            }, 300)
        }

        exitFullscreenButton.setOnClickListener {
            isFullscreen = false
            isFabMenuVisible = false
            normalLayout.visibility = View.VISIBLE
            fullscreenLayout.visibility = View.GONE
            fabMenu.visibility = View.GONE
            fabMenuLayout.visibility = View.GONE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            chartView.setBalances(currentBalances)
            chartView.post {
                chartView.requestLayout()
                chartView.invalidate()
                Log.d("FinanceMonitor", "Exit Fullscreen: Non-fullscreen chart forced layout, size: ${chartView.width}x${chartView.height}")
            }
            normalLayout.requestLayout()
            normalLayout.invalidate()
            Log.d("FinanceMonitor", "Exited fullscreen, balances: ${currentBalances.size}, normal layout visible")
        }

        fabMenu.setOnClickListener {
            isFabMenuVisible = !isFabMenuVisible
            fabMenuLayout.visibility = if (isFabMenuVisible) View.VISIBLE else View.GONE
            Log.d("FinanceMonitor", "FAB menu toggled, visible: $isFabMenuVisible")
        }
    }

    private fun recalculateBalances() {
        val foodExpenseInput = findViewById<EditText>(
            resources.getIdentifier("food_expense_input", "id", packageName)
        )
        val allianceBalanceInput = findViewById<EditText>(
            resources.getIdentifier("alliance_balance_input", "id", packageName)
        )
        val cimbBalanceInput = findViewById<EditText>(
            resources.getIdentifier("cimb_balance_input", "id", packageName)
        )
        val rhbBalanceInput = findViewById<EditText>(
            resources.getIdentifier("rhb_balance_input", "id", packageName)
        )
        val monthsInput = findViewById<EditText>(
            resources.getIdentifier("months_input", "id", packageName)
        )

        val foodExpense = foodExpenseInput.text.toString().toDoubleOrNull() ?: 0.0
        val allianceBalance = allianceBalanceInput.text.toString().toDoubleOrNull() ?: 0.0
        val cimbBalance = cimbBalanceInput.text.toString().toDoubleOrNull() ?: 0.0
        val rhbBalance = rhbBalanceInput.text.toString().toDoubleOrNull() ?: 0.0
        val months = monthsInput.text.toString().toIntOrNull() ?: 1

        if (months <= 0) {
            Toast.makeText(this, "Please enter a valid number of months", Toast.LENGTH_SHORT).show()
            Log.w("FinanceMonitor", "Invalid months ($months) during recalculation")
            return
        }

        val (balances, lowestBalance, lowestBalanceDate) = calculateBalance(foodExpense, allianceBalance, cimbBalance, rhbBalance, months)
        currentBalances = balances
        chartView.setBalances(currentBalances)
        chartView.post {
            chartView.requestLayout()
            chartView.invalidate()
            Log.d("FinanceMonitor", "Recalculate: Non-fullscreen chart forced layout, size: ${chartView.width}x${chartView.height}")
        }
        chartViewFullscreen.setBalances(currentBalances)
        chartViewFullscreen.requestLayout()
        chartViewFullscreen.invalidate()
        lowestBalanceView.text = getString(
            resources.getIdentifier("lowest_balance", "string", packageName),
            lowestBalance
        )
        lowestBalanceDateView.text = getString(
            resources.getIdentifier("lowest_balance_date", "string", packageName),
            lowestBalanceDate?.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) ?: "N/A"
        )
        Log.d("FinanceMonitor", "Recalculated ${currentBalances.size} balances, lowest: $lowestBalance on $lowestBalanceDate")
    }

    private fun saveData() {
        val prefs = getSharedPreferences("FinanceMonitorPrefs", Context.MODE_PRIVATE)
        with(prefs.edit()) {
            val foodExpenseInput = findViewById<EditText>(
                resources.getIdentifier("food_expense_input", "id", packageName)
            )
            val allianceBalanceInput = findViewById<EditText>(
                resources.getIdentifier("alliance_balance_input", "id", packageName)
            )
            val cimbBalanceInput = findViewById<EditText>(
                resources.getIdentifier("cimb_balance_input", "id", packageName)
            )
            val rhbBalanceInput = findViewById<EditText>(
                resources.getIdentifier("rhb_balance_input", "id", packageName)
            )
            val monthsInput = findViewById<EditText>(
                resources.getIdentifier("months_input", "id", packageName)
            )
            putString("food_expense", foodExpenseInput.text.toString())
            putString("alliance_balance", allianceBalanceInput.text.toString())
            putString("cimb_balance", cimbBalanceInput.text.toString())
            putString("rhb_balance", rhbBalanceInput.text.toString())
            putString("months", monthsInput.text.toString())
            val movementsString = extraMovements.joinToString(";") {
                "${it.date},${it.description},${it.amount},${it.isRecurring},${it.excludedDates.joinToString("|") { d -> d.toString() }}"
            }
            putString("extra_movements", movementsString)
            apply()
            Log.d("FinanceMonitor", "Saved movements: $movementsString")
        }
    }

    private fun loadData() {
        val prefs = getSharedPreferences("FinanceMonitorPrefs", Context.MODE_PRIVATE)
        val movementsString = prefs.getString("extra_movements", "") ?: ""
        if (movementsString.isNotEmpty()) {
            extraMovements.clear()
            movementsString.split(";").forEach { movement ->
                val parts = movement.split(",")
                if (parts.size >= 4) {
                    try {
                        val date = LocalDate.parse(parts[0], DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                        val desc = parts[1]
                        val amount = parts[2].toDoubleOrNull() ?: 0.0
                        val isRecurring = parts[3].toBoolean()
                        val excludedDates = if (parts.size > 4 && parts[4].isNotEmpty()) {
                            parts[4].split("|").mapNotNull {
                                try {
                                    LocalDate.parse(it, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                                } catch (e: DateTimeParseException) {
                                    null
                                }
                            }.toMutableList()
                        } else {
                            mutableListOf()
                        }
                        extraMovements.add(ExtraMovement(date, desc, amount, isRecurring, excludedDates))
                    } catch (e: Exception) {
                        Log.d("FinanceMonitor", "Failed to load movement: $movement")
                    }
                }
            }
            updateMovementList()
        }
    }

    private fun updateMovementList() {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val startDate = LocalDate.now()
        val months = try {
            findViewById<EditText>(
                resources.getIdentifier("months_input", "id", packageName)
            ).text.toString().toIntOrNull() ?: 1
        } catch (e: Exception) {
            1
        }
        val endDate = startDate.plusMonths(months.toLong())
        val movementItems = mutableListOf<String>()
        movementItems.add("Select Movement")

        val text = buildString {
            append("Extra Movements:\n")
            extraMovements.forEach { movement ->
                if (movement.isRecurring) {
                    var currentDate = movement.date
                    while (!currentDate.isAfter(endDate)) {
                        if (!movement.excludedDates.contains(currentDate) && !currentDate.isBefore(startDate)) {
                            append("$currentDate: ${movement.description} - RM ${"%.2f".format(movement.amount)} (Recurring)\n")
                            movementItems.add("${movement.description} on $currentDate")
                        }
                        currentDate = currentDate.plusMonths(1)
                    }
                } else if (!movement.excludedDates.contains(movement.date) && !movement.date.isAfter(endDate) && !movement.date.isBefore(startDate)) {
                    append("${movement.date}: ${movement.description} - RM ${"%.2f".format(movement.amount)}\n")
                    movementItems.add("${movement.description} on ${movement.date}")
                }
            }
        }
        movementListView.text = text
        adapter.clear()
        adapter.addAll(movementItems)
        adapter.notifyDataSetChanged()
        Log.d("FinanceMonitor", "Updated movement list for $months months: $text")
    }

    private fun calculateBalance(
        dailyFoodExpense: Double,
        allianceBalance: Double,
        cimbBalance: Double,
        rhbBalance: Double,
        months: Int
    ): Triple<List<Double>, Double, LocalDate?> {
        val totalInitialBalance = (allianceBalance - 20.0) + (cimbBalance - 20.0) + rhbBalance
        val startDate = LocalDate.now()
        val endDate = startDate.plusMonths(months.toLong())
        val days = ChronoUnit.DAYS.between(startDate, endDate).toInt() + 1
        val balances = MutableList(days) { 0.0 }

        // Calculate initial balance including current day's movements
        var initialBalance = totalInitialBalance
        extraMovements.forEach { movement ->
            if (movement.isRecurring) {
                val movementDate = movement.date
                if (movementDate.dayOfMonth == startDate.dayOfMonth &&
                    !movement.excludedDates.contains(startDate)) {
                    initialBalance += movement.amount
                }
            } else if (movement.date == startDate && !movement.excludedDates.contains(startDate)) {
                initialBalance += movement.amount
            }
        }
        balances[0] = initialBalance
        var lowestBalance = initialBalance
        var lowestBalanceDate: LocalDate? = startDate

        for (i in 1 until days) {
            val currentDate = startDate.plusDays(i.toLong())
            var dailyBalance = balances[i - 1] - dailyFoodExpense
            extraMovements.forEach { movement ->
                if (movement.isRecurring) {
                    val movementDate = movement.date
                    if (movementDate.dayOfMonth == currentDate.dayOfMonth &&
                        !currentDate.isBefore(movementDate) &&
                        !currentDate.isAfter(endDate) &&
                        !movement.excludedDates.contains(currentDate)) {
                        dailyBalance += movement.amount
                    }
                } else if (movement.date == currentDate && !movement.excludedDates.contains(currentDate)) {
                    dailyBalance += movement.amount
                }
            }
            balances[i] = dailyBalance
            if (dailyBalance < lowestBalance) {
                lowestBalance = dailyBalance
                lowestBalanceDate = currentDate
            }
        }
        Log.d("FinanceMonitor", "Calculated balances: ${balances.size}, lowest: $lowestBalance on $lowestBalanceDate, initial balance with movements: ${balances[0]}")
        return Triple(balances, lowestBalance, lowestBalanceDate)
    }
}

data class ExtraMovement(
    val date: LocalDate,
    val description: String,
    val amount: Double,
    val isRecurring: Boolean = false,
    val excludedDates: MutableList<LocalDate> = mutableListOf()
)