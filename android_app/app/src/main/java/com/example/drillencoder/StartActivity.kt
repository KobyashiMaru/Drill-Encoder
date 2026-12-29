package com.example.drillencoder

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.TextInputLayout

class StartActivity : AppCompatActivity() {

    private lateinit var actvModel: AutoCompleteTextView
    private lateinit var actvInference: AutoCompleteTextView
    private lateinit var btnOpenCamera: Button
    private lateinit var ivWormhole: ImageView
    private lateinit var tilModel: TextInputLayout
    private lateinit var tilInference: TextInputLayout
    private lateinit var tvTitle: android.widget.TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_start)

        actvModel = findViewById(R.id.actvModel)
        actvInference = findViewById(R.id.actvInference)
        btnOpenCamera = findViewById(R.id.btnOpenCamera)
        ivWormhole = findViewById(R.id.ivWormhole)
        tilModel = findViewById(R.id.tilModel)
        tilInference = findViewById(R.id.tilInference)
        tvTitle = findViewById(R.id.tvTitle)

        setupDropdowns()
        setupButton()
    }

    override fun onResume() {
        super.onResume()
        resetUI()
    }

    private fun resetUI() {
        // Reset UI elements visibility and alpha
        tvTitle.alpha = 1f
        tilModel.alpha = 1f
        tilInference.alpha = 1f
        btnOpenCamera.alpha = 1f
        
        // Hide wormhole and reset its properties
        ivWormhole.visibility = View.INVISIBLE
        ivWormhole.scaleX = 1f
        ivWormhole.scaleY = 1f
        ivWormhole.rotation = 0f
        ivWormhole.alpha = 0f
    }

    private fun setupDropdowns() {
        val inferenceMethods = listOf("ToF", "Pure Vision")
        actvInference.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, inferenceMethods))
        offerModels()

        actvModel.setOnItemClickListener { _, _, _, _ -> validateSelection() }
        actvInference.setOnItemClickListener { _, _, _, _ ->
            offerModels()
            validateSelection()
        }
    }

    /** The model menu depends on the mode. A model that the mode does not have makes way for the first one that it has. */
    private fun offerModels() {
        val models = listOf("yolov11n-640", "yolov11n-416", "yolov26n-640", "yolov26n-416")
        val offered = if (actvInference.text.toString() == "Pure Vision") Solution.values().map { it.title } else models
        actvModel.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, offered))
        if (actvModel.text.isNotEmpty() && actvModel.text.toString() !in offered) actvModel.setText(offered.first(), false)
    }

    /** Android has put the choices back after the phone was turned. The menus and the button have to follow. */
    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        setupDropdowns()
        validateSelection()
    }

    private fun validateSelection() {
        val isModelSelected = actvModel.text.isNotEmpty()
        val isInferenceSelected = actvInference.text.isNotEmpty()
        btnOpenCamera.isEnabled = isModelSelected && isInferenceSelected
    }

    private fun setupButton() {
        btnOpenCamera.setOnClickListener {
            startWormholeAnimation()
        }
    }

    private fun startWormholeAnimation() {
        // Launch Camera Immediately
        val intent = Intent(this@StartActivity, MainActivity::class.java)
        intent.putExtra("INFERENCE_METHOD", actvInference.text.toString())
        intent.putExtra("MODEL_TYPE", actvModel.text.toString())
        startActivity(intent)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
