package com.example.accessibank.firestore.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.R
import com.example.accessibank.firestore.model.FirestoreTransaction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FirestoreTransactionAdapter : RecyclerView.Adapter<FirestoreTransactionAdapter.TxViewHolder>() {

    private val items = mutableListOf<FirestoreTransaction>()
    private var onItemLongClickListener: ((Int) -> Boolean)? = null

    fun updateTransactions(newItems: List<FirestoreTransaction>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun setOnItemLongClickListener(listener: (Int) -> Boolean) {
        onItemLongClickListener = listener
    }

    fun getItemAt(position: Int): FirestoreTransaction? = items.getOrNull(position)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TxViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_transaction, parent, false)
        return TxViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: TxViewHolder, position: Int) {
        holder.bind(items[position])
        holder.itemView.setOnLongClickListener {
            onItemLongClickListener?.invoke(position) ?: false
        }
    }

    class TxViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvDesc: TextView = itemView.findViewById(R.id.tvTxDesc)
        private val tvAmount: TextView = itemView.findViewById(R.id.tvTxAmount)
        private val tvDate: TextView = itemView.findViewById(R.id.tvTxDate)
        private val tvTxType: TextView = itemView.findViewById(R.id.tvTxType)
        private val statusIndicator: View = itemView.findViewById(R.id.statusIndicator)

        fun bind(tx: FirestoreTransaction) {
            tvDesc.text = tx.description

            val rands = tx.amountCents / 100
            val cents = tx.amountCents % 100
            val amountText = "R ${rands}.${cents.toString().padStart(2, '0')}"

            val isCredit = tx.type == "CREDIT"
            val amountColor = if (isCredit) {
                android.R.color.holo_green_dark
            } else {
                android.R.color.holo_red_dark
            }

            if (isCredit) {
                tvAmount.text = "+$amountText"
                tvTxType.text = "Received"
            } else {
                tvAmount.text = "-$amountText"
                tvTxType.text = "Sent"
            }

            val resolvedColor = itemView.context.getColor(amountColor)
            tvAmount.setTextColor(resolvedColor)
            statusIndicator.setBackgroundColor(resolvedColor)
            tvTxType.setTextColor(resolvedColor)

            tvDate.text = DATE_FORMAT.get().format(tx.dateUtcMillis ?: Date())

            val typeText = if (isCredit) "Received" else "Sent"
            val contentDescription = "$typeText $amountText for ${tx.description} on ${tvDate.text}"
            itemView.contentDescription = contentDescription
        }
    }

    companion object {
        private val DATE_FORMAT = ThreadLocal.withInitial {
            SimpleDateFormat("d MMMM yyyy, HH:mm", Locale.getDefault())
        }
    }
}
