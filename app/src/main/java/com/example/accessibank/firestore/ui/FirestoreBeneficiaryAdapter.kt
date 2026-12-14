package com.example.accessibank.firestore.ui

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.R
import com.example.accessibank.firestore.model.FirestoreBeneficiary

class FirestoreBeneficiaryAdapter : RecyclerView.Adapter<FirestoreBeneficiaryAdapter.BeneficiaryViewHolder>() {

    private var beneficiaries: List<FirestoreBeneficiary> = listOf()
    private var onItemClickListener: ((Int) -> Unit)? = null
    private var onEditClickListener: ((FirestoreBeneficiary) -> Unit)? = null
    private var onDeleteClickListener: ((FirestoreBeneficiary) -> Unit)? = null

    fun updateBeneficiaries(newBeneficiaries: List<FirestoreBeneficiary>) {
        beneficiaries = newBeneficiaries
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): FirestoreBeneficiary? {
        return if (position in beneficiaries.indices) beneficiaries[position] else null
    }

    fun setOnItemClickListener(listener: (Int) -> Unit) {
        onItemClickListener = listener
    }

    fun setOnEditClickListener(listener: (FirestoreBeneficiary) -> Unit) {
        android.util.Log.d("BeneficiaryAdapter", "setOnEditClickListener called")
        onEditClickListener = listener
    }

    fun setOnDeleteClickListener(listener: (FirestoreBeneficiary) -> Unit) {
        android.util.Log.d("BeneficiaryAdapter", "setOnDeleteClickListener called")
        onDeleteClickListener = listener
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BeneficiaryViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_beneficiary, parent, false)
        return BeneficiaryViewHolder(view)
    }

    override fun onBindViewHolder(holder: BeneficiaryViewHolder, position: Int) {
        val beneficiary = beneficiaries[position]
        holder.bind(beneficiary, onEditClickListener, onDeleteClickListener)

        holder.itemView.setOnClickListener {
            onItemClickListener?.invoke(position)
        }
    }

    override fun getItemCount(): Int = beneficiaries.size

    class BeneficiaryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvBeneficiaryName: TextView = itemView.findViewById(R.id.tvBeneficiaryName)
        private val tvBankName: TextView = itemView.findViewById(R.id.tvBankName)
        private val tvAccountNumber: TextView = itemView.findViewById(R.id.tvBeneficiaryAccountNumber)
        private val tvNickname: TextView = itemView.findViewById(R.id.tvNickname)
        private val ivMoreOptions: ImageView = itemView.findViewById(R.id.ivMoreOptions)
        
        private var currentBeneficiary: FirestoreBeneficiary? = null
        private var onEditClickListener: ((FirestoreBeneficiary) -> Unit)? = null
        private var onDeleteClickListener: ((FirestoreBeneficiary) -> Unit)? = null

        fun bind(beneficiary: FirestoreBeneficiary, onEditClickListener: ((FirestoreBeneficiary) -> Unit)?, onDeleteClickListener: ((FirestoreBeneficiary) -> Unit)?) {
            // Store the current beneficiary and listeners
            this.currentBeneficiary = beneficiary
            this.onEditClickListener = onEditClickListener
            this.onDeleteClickListener = onDeleteClickListener
            
            android.util.Log.d("BeneficiaryAdapter", "bind called for ${beneficiary.beneficiaryName} - editListener: ${onEditClickListener != null}, deleteListener: ${onDeleteClickListener != null}")
            tvBeneficiaryName.text = beneficiary.beneficiaryName
            tvBankName.text = beneficiary.bankName
            
            // Display semi-censored account number (show last 4 digits)
            if (beneficiary.beneficiaryAccountNumber.isNotEmpty() && beneficiary.beneficiaryAccountNumber.length >= 4) {
                val lastFour = beneficiary.beneficiaryAccountNumber.takeLast(4)
                tvAccountNumber.text = "****$lastFour"
            } else {
                tvAccountNumber.text = beneficiary.beneficiaryAccountNumber
            }

            if (beneficiary.nickname.isNotBlank()) {
                tvNickname.visibility = TextView.VISIBLE
                tvNickname.text = "\"${beneficiary.nickname}\""
            } else {
                tvNickname.visibility = TextView.GONE
            }

            // Set up more options button
            ivMoreOptions.setOnClickListener { view ->
                showOptionsDropdown(view, currentBeneficiary!!, this.onEditClickListener, this.onDeleteClickListener)
            }

            // Accessibility - Updated to indicate it's clickable for payment
            val description = if (beneficiary.nickname.isNotBlank()) {
                "Tap to pay beneficiary ${beneficiary.beneficiaryName}, nickname ${beneficiary.nickname}, ${beneficiary.bankName}, account ending in ${beneficiary.beneficiaryAccountNumber.takeLast(4)}"
            } else {
                "Tap to pay beneficiary ${beneficiary.beneficiaryName}, ${beneficiary.bankName}, account ending in ${beneficiary.beneficiaryAccountNumber.takeLast(4)}"
            }
            itemView.contentDescription = description
        }

        private fun showOptionsDropdown(anchorView: View, beneficiary: FirestoreBeneficiary, onEditClickListener: ((FirestoreBeneficiary) -> Unit)?, onDeleteClickListener: ((FirestoreBeneficiary) -> Unit)?) {
            android.util.Log.d("BeneficiaryAdapter", "showOptionsDropdown called - editListener: ${onEditClickListener != null}, deleteListener: ${onDeleteClickListener != null}")
            val context = anchorView.context
            val inflater = LayoutInflater.from(context)
            val dropdownView = inflater.inflate(R.layout.dropdown_beneficiary_options, null)
            
            // Measure the dropdown view to get its dimensions
            dropdownView.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            
            val popupWindow = PopupWindow(
                dropdownView,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
            )
            
            // Set theme-aware colors
            val typedValue = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.textColorPrimary, typedValue, true)
            val textColor = typedValue.data
            
            val editOption = dropdownView.findViewById<TextView>(R.id.tvEdit)
            val deleteOption = dropdownView.findViewById<TextView>(R.id.tvDelete)
            
            editOption.setTextColor(textColor)
            deleteOption.setTextColor(context.getColor(android.R.color.holo_red_dark))
            
            editOption.setOnClickListener {
                android.util.Log.d("BeneficiaryAdapter", "Edit clicked for beneficiary: ${beneficiary.beneficiaryName}")
                popupWindow.dismiss()
                onEditClickListener?.invoke(beneficiary)
            }
            
            deleteOption.setOnClickListener {
                android.util.Log.d("BeneficiaryAdapter", "Delete clicked for beneficiary: ${beneficiary.beneficiaryName}")
                popupWindow.dismiss()
                onDeleteClickListener?.invoke(beneficiary)
            }
            
            // Position dropdown to the left of the anchor view
            val dropdownWidth = dropdownView.measuredWidth
            val anchorWidth = anchorView.width
            val xOffset = anchorWidth - dropdownWidth
            
            // Show dropdown
            popupWindow.showAsDropDown(anchorView, xOffset, 0)
        }
    }
}
