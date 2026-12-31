package com.adam.pertepiece

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class DeclarationAdapter(
    private var lignes: List<LigneAccueil>,
    private val onItemClick: (Declaration) -> Unit
) : RecyclerView.Adapter<DeclarationAdapter.DeclarationViewHolder>() {

    class DeclarationViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivVignette: ImageView = view.findViewById(R.id.ivVignette)
        val tvDocType: TextView = view.findViewById(R.id.tvDocType)
        val tvStatus: TextView = view.findViewById(R.id.tvStatus)
        val tvDateLieu: TextView = view.findViewById(R.id.tvDateLieu)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeclarationViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_declaration, parent, false)
        return DeclarationViewHolder(view)
    }

    override fun onBindViewHolder(holder: DeclarationViewHolder, position: Int) {
        val ligne = lignes[position]
        val declaration = ligne.declaration

        holder.ivVignette.setImageResource(declaration.piece.vignette)
        holder.tvDocType.text = declaration.piece.nom
        holder.tvStatus.text = ligne.phraseStatut
        holder.tvStatus.setTextColor(ContextCompat.getColor(holder.itemView.context, declaration.statut.couleurListe))
        holder.tvDateLieu.text = ligne.dateEtLieu

        holder.itemView.setOnClickListener {
            onItemClick(declaration)
        }
    }

    override fun getItemCount() = lignes.size

    fun updateList(nouvelles: List<LigneAccueil>) {
        lignes = nouvelles
        notifyDataSetChanged()
    }
}
