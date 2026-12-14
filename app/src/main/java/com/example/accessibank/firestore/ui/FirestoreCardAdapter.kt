package com.example.accessibank.firestore.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.R
import com.example.accessibank.firestore.model.FirestoreCard

class FirestoreCardAdapter : RecyclerView.Adapter<FirestoreCardAdapter.CardViewHolder>() {

    private var cards: List<FirestoreCard> = listOf()
    private var onItemClickListener: ((Int) -> Unit)? = null
    private var onItemLongClickListener: ((Int) -> Boolean)? = null

    fun updateCards(newCards: List<FirestoreCard>) {
        cards = newCards
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): FirestoreCard? {
        return if (position in cards.indices) cards[position] else null
    }

    fun setOnItemClickListener(listener: (Int) -> Unit) {
        onItemClickListener = listener
    }

    fun setOnItemLongClickListener(listener: (Int) -> Boolean) {
        onItemLongClickListener = listener
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_card, parent, false)
        return CardViewHolder(view)
    }

    override fun onBindViewHolder(holder: CardViewHolder, position: Int) {
        val card = cards[position]
        holder.bind(card)

        holder.itemView.setOnClickListener {
            onItemClickListener?.invoke(position)
        }

        holder.itemView.setOnLongClickListener {
            onItemLongClickListener?.invoke(position) ?: false
        }
    }

    override fun getItemCount(): Int = cards.size

    class CardViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvCardName: TextView = itemView.findViewById(R.id.tvCardName)
        private val tvCardNumber: TextView = itemView.findViewById(R.id.tvCardNumber)
        private val tvCardType: TextView = itemView.findViewById(R.id.tvCardType)
        private val tvCardStatus: TextView = itemView.findViewById(R.id.tvCardStatus)
        private val tvCardExpiry: TextView = itemView.findViewById(R.id.tvCardExpiry)

        fun bind(card: FirestoreCard) {
            tvCardName.text = card.cardName
            tvCardNumber.text = card.getMaskedCardNumber()
            tvCardType.text = card.cardType
            tvCardStatus.text = card.status
            tvCardExpiry.text = "Expires: ${card.expiryMonth.toString().padStart(2, '0')}/${card.expiryYear}"

            // Set status color
            when (card.status) {
                "ACTIVE" -> tvCardStatus.setTextColor(itemView.context.getColor(android.R.color.holo_green_dark))
                "FROZEN" -> tvCardStatus.setTextColor(itemView.context.getColor(android.R.color.holo_blue_dark))
                "CANCELLED" -> tvCardStatus.setTextColor(itemView.context.getColor(android.R.color.holo_red_dark))
            }

            // Accessibility
            itemView.contentDescription = "${card.cardName}, ${card.cardType} card ending in ${card.getLastFourDigits()}, status ${card.status}"
        }
    }
}

