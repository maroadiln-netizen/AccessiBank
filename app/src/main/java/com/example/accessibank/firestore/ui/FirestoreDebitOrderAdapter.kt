package com.example.accessibank.firestore.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.R
import com.example.accessibank.firestore.model.FirestoreDebitOrder
import java.text.SimpleDateFormat
import java.util.Locale

class FirestoreDebitOrderAdapter : RecyclerView.Adapter<FirestoreDebitOrderAdapter.DebitOrderViewHolder>() {

    private var debitOrders: List<FirestoreDebitOrder> = listOf()
    private var onItemClickListener: ((Int) -> Unit)? = null

    fun updateDebitOrders(newDebitOrders: List<FirestoreDebitOrder>) {
        debitOrders = newDebitOrders
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): FirestoreDebitOrder? {
        return if (position in debitOrders.indices) debitOrders[position] else null
    }

    fun setOnItemClickListener(listener: (Int) -> Unit) {
        onItemClickListener = listener
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DebitOrderViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_debit_order, parent, false)
        return DebitOrderViewHolder(view)
    }

    override fun onBindViewHolder(holder: DebitOrderViewHolder, position: Int) {
        val debitOrder = debitOrders[position]
        holder.bind(debitOrder)

        holder.itemView.setOnClickListener {
            onItemClickListener?.invoke(position)
        }
    }

    override fun getItemCount(): Int = debitOrders.size

    class DebitOrderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvCompanyName: TextView = itemView.findViewById(R.id.tvCompanyName)
        private val tvAmount: TextView = itemView.findViewById(R.id.tvDebitAmount)
        private val tvFrequency: TextView = itemView.findViewById(R.id.tvFrequency)
        private val tvStatus: TextView = itemView.findViewById(R.id.tvDebitStatus)
        private val tvNextPayment: TextView = itemView.findViewById(R.id.tvNextPayment)

        fun bind(debitOrder: FirestoreDebitOrder) {
            tvCompanyName.text = debitOrder.companyName
            
            val rands = debitOrder.amountCents / 100
            val cents = debitOrder.amountCents % 100
            tvAmount.text = "R ${rands}.${cents.toString().padStart(2, '0')}"
            
            // Format frequency for display (convert test frequencies to readable format)
            tvFrequency.text = when (debitOrder.frequency) {
                "TEST_10_SEC" -> "10s TEST"
                "TEST_20_SEC" -> "20s TEST"
                "TEST_30_SEC" -> "30s TEST"
                else -> debitOrder.frequency
            }
            tvStatus.text = debitOrder.status

            // Format next payment date
            if (debitOrder.nextPaymentDate != null) {
                val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                tvNextPayment.text = "Next: ${dateFormat.format(debitOrder.nextPaymentDate)}"
            } else {
                tvNextPayment.text = "Next: Not scheduled"
            }

            // Set status color
            when (debitOrder.status) {
                "ACTIVE" -> tvStatus.setTextColor(itemView.context.getColor(android.R.color.holo_green_dark))
                "STOPPED" -> tvStatus.setTextColor(itemView.context.getColor(android.R.color.holo_orange_dark))
                "PENDING_APPROVAL" -> tvStatus.setTextColor(itemView.context.getColor(android.R.color.holo_blue_dark))
                "REJECTED" -> tvStatus.setTextColor(itemView.context.getColor(android.R.color.holo_red_dark))
                "REVERSED" -> tvStatus.setTextColor(itemView.context.getColor(android.R.color.holo_purple))
                "FAILED" -> tvStatus.setTextColor(itemView.context.getColor(android.R.color.holo_red_dark))
            }

            // Accessibility
            itemView.contentDescription = "Debit order to ${debitOrder.companyName}, amount R ${rands}.${cents.toString().padStart(2, '0')}, ${debitOrder.frequency}, status ${debitOrder.status}"
        }
    }
}

