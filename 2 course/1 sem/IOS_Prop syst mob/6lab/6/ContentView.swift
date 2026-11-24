//
//  ContentView.swift
//  6
//
//  Created by student on 16.11.2026.
//

import SwiftUI

struct ContentView: View {
    // общие данные для всех экранов приложения
    @StateObject private var network = NetworkMonitor()
    @StateObject private var favorites = FavoritesStore()
    
    var body: some View {
        RootView()
            .environmentObject(network)
            .environmentObject(favorites)
    }
}

#Preview {
    ContentView()
}
